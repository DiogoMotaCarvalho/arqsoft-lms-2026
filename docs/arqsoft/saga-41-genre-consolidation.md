# Genre consolidation saga (issue #41)

Author: diogo. Rubric item: ARQSOFT 2.2 (the group has one student, who implements the stories of Students A, B and C).

This document describes how a librarian consolidates a redundant genre into another existing genre with one request, how `lms-library-process` orchestrates the steps in lms-books and lms-readers (ADR 0007), and the reusable saga framework that #42 and #43 build on. The sequence view is `docs/arqsoft/views/seq-41-genre-consolidation.png`. Messaging conventions follow `docs/arqsoft/messaging.md`.

## 1. Process API

| Request | Role | Answer |
|---|---|---|
| `POST /api/v1/genres/{id}/consolidation` with `{"targetGenreId": "..."}` | `LIBRARIAN` | `200` saga completed; `409` saga rejected or compensated (with `failureReason`); `202` with `Location: /api/v1/operations/{sagaId}` when no outcome is known after 5 s; `400` when `{id}` equals `targetGenreId` or the target is missing; `403` for other roles |
| `GET /api/v1/operations/{id}` | any authenticated user | `200` with the operation, `404` when unknown |

A genre id is the genre name, which is unique in lms-books and is the value that lms-readers stores as an interest. The gateway already routes `/api/v1/**` to `lms-library-process`.

Body of every answer (`OperationView`):

```json
{
  "operationId": "1f0c…",
  "type": "GenreConsolidation",
  "status": "COMPLETED",
  "step": "FinalizeGenreMerge",
  "result": {"sourceGenreId": "Romance", "targetGenreId": "Thriller",
             "movedIsbns": ["9789723716160"], "booksMoved": 1, "readersUpdated": 100},
  "failureReason": null
}
```

## 2. Steps and compensation

```mermaid
sequenceDiagram
  participant P as lms-library-process
  participant B as lms-books
  participant R as lms-readers
  P->>B: ConsolidateGenre
  alt rejected (unknown genre, same genre, merged genre)
    B-->>P: CommandRejected
    Note over P: COMPENSATED, 409
  else accepted
    B-->>P: GenreConsolidated {movedIsbns}
    P->>R: ReplaceGenreInterest
    alt succeeded
      R-->>P: GenreInterestReplaced {readersUpdated}
      P->>B: FinalizeGenreMerge
      B-->>P: GenreMergeFinalized
      B--)B: books.genre.merged
      Note over P: COMPLETED, 200
    else fails 3 times
      R-->>P: CommandFailed
      P->>B: RevertGenreConsolidation {isbns}
      B-->>P: GenreConsolidationReverted
      Note over P: COMPENSATED, 409
    end
  end
```

| Step | Data owner | Local transaction | Compensation |
|---|---|---|---|
| `ConsolidateGenre` | lms-books | Validates that both genres exist, differ and are not merged; marks the source `MERGED` (`genre.merged_into = target`); moves every book of the source to the target; announces each moved book as `BookUpdated` | `RevertGenreConsolidation` |
| `ReplaceGenreInterest` | lms-readers | Replaces the source with the target in the interests of every reader, without duplicates and in place | none (pivot: one transaction) |
| `FinalizeGenreMerge` | lms-books | Moves books classified in the source since step 1, deletes the source genre and publishes `books.genre.merged` | none (retriable forward step) |
| `RevertGenreConsolidation` | lms-books | Gives back the source genre to every moved book that is still in the target and clears the `MERGED` state | — |

The `MERGED` state is the soft state of ADR 0007: between step 1 and step 3 other requests can see the source genre as merged, and the revert can still restore it. After step 3 no book references the source genre and no reader lists it as an interest.

## 3. Messages

All commands and replies go through `lms.commands` and the outbox of the sender; the correlation id is the saga id.

| Message | Routing key | Sender → consumer queue | Payload |
|---|---|---|---|
| `ConsolidateGenre` | `books.genre.consolidate` | process → `books.genres` | `sourceGenreId`, `targetGenreId` |
| `FinalizeGenreMerge` | `books.genre.finalize-merge` | process → `books.genres` | `sourceGenreId`, `targetGenreId` |
| `RevertGenreConsolidation` | `books.genre.revert-consolidation` | process → `books.genres` | `sourceGenreId`, `targetGenreId`, `isbns` |
| `ReplaceGenreInterest` | `readers.interest.replace-genre` | process → `readers.interests` | `sourceGenreId`, `targetGenreId` |
| `GenreConsolidated`, `GenreMergeFinalized`, `GenreConsolidationReverted` | `process.replies` | lms-books → `process.replies` | `sourceGenreId`, `targetGenreId`, `movedIsbns`, `booksMoved` |
| `GenreInterestReplaced` | `process.replies` | lms-readers → `process.replies` | `sourceGenreId`, `targetGenreId`, `readersUpdated` |
| `CommandRejected` | `process.replies` | data owner → `process.replies` | `command`, `reason` (a business rule refuses the command) |
| `CommandFailed` | `process.replies` | lms-readers → `process.replies` | `command`, `reason` (the handler failed 3 times; the command also goes to `<queue>.dlq`) |

Events on `lms.events` published by lms-books for the read model of #40:

| Event | Routing key | Payload | Published when |
|---|---|---|---|
| `GenreMerged` | `books.genre.merged` | `sourceGenre`, `targetGenre` (genre names) | Step 3 |
| `BookCreated` | `books.book.created` | `isbn`, `title`, `genre` (name), `authors` (names), `description`, `version` | `PUT /api/books/{isbn}` creates a book |
| `BookUpdated` | `books.book.updated` | `isbn`, `title`, `genre` (name), `authors` (names), `description`, `version` | `PATCH /api/books/{isbn}`, and each book that step 1, step 3 or the revert moves to another genre |

`version` is the JPA `@Version` of the book after the change, so a consumer can ignore an older event (as the replicas of #39 do).

## 4. Saga framework (reused by #42 and #43)

| Element | Package (`lms-library-process`) | Responsibility |
|---|---|---|
| `SagaInstance`, `SagaStatus` | `sagamanagement.model` | Persisted state: type, status (`STARTED`, `COMPLETED`, `COMPENSATING`, `COMPENSATED`), current step, JSON data, failure reason, optimistic version |
| `SagaDefinition` | `sagamanagement.services` | Interface of one saga: `type()`, `onReply(saga, reply)`, `onFailure(saga, failure)` |
| `SagaMessaging` | `sagamanagement.services` | Sends a command through the outbox with the saga id as correlation id and records it as the current step (same transaction as the saga change) |
| `SagaDataMapper` | `sagamanagement.services` | Reads and writes the JSON data of a saga |
| `SagaReplyDispatcher`, `SagaReplyListener` | `sagamanagement.services`, `…infrastructure.messaging` | Consume `process.replies` idempotently, load the saga by correlation id, ignore replies for unknown or finished sagas, route `CommandRejected`/`CommandFailed` to `onFailure` and other types to `onReply` |
| `SagaOutcomeAwaiter` | `sagamanagement.services` | Reads the saga from the database every 100 ms for at most 5 s (`lms.saga.wait-ms`, `lms.saga.poll-ms`); any instance can process the replies |
| `OperationResponses`, `OperationController` | `sagamanagement.api` | Map a saga to 200, 409 or 202 + `Location`; serve `/api/v1/operations/{id}` |
| `CommandFailureRecoverer` | `shared.messaging` of lms-readers | Spring AMQP recoverer: after the third failed attempt of a message from `lms.commands`, sends `CommandFailed` directly to `process.replies` and then dead-letters the message |

A new saga adds one `SagaDefinition` bean with a `start` method, its message constants and a controller that calls `start`, `SagaOutcomeAwaiter.await` and `OperationResponses.outcome`. A participant that must report technical failures copies `CommandFailureRecoverer`.

## 5. Evidence

| Item | Location |
|---|---|
| Orchestrator: happy path, rejection, compensation, replies for another step (unit, mocked message gateway) | `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/genreconsolidation/services/GenreConsolidationSagaTest.java` |
| Framework: dispatch, bounded wait, 200/409/202 mapping, API and roles | `…/sagamanagement/services/SagaReplyDispatcherTest.java`, `SagaOutcomeAwaiterTest.java`, `…/sagamanagement/api/OperationResponsesTest.java`, `…/genreconsolidation/api/GenreConsolidationControllerTest.java` |
| Orchestrator against PostgreSQL and RabbitMQ | `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/messaging/GenreConsolidationSagaIntegrationTest.java` |
| lms-books handlers (unit and Testcontainers) | `services/lms-books/src/test/java/pt/psoft/g1/psoftg1/genremanagement/services/GenreConsolidationServiceImplTest.java`, `…/messaging/GenreConsolidationIntegrationTest.java` |
| lms-readers handler, `CommandFailed` and dead letter (unit and Testcontainers) | `services/lms-readers/src/test/java/pt/psoft/g1/psoftg1/readermanagement/services/GenreInterestServiceImplTest.java`, `…/shared/messaging/CommandFailureRecovererTest.java`, `…/messaging/GenreInterestIntegrationTest.java` |
| Demonstration on `lms-arq`: rejection, happy path, compensation with the writes to `reader_genre_interest` failing | `services/lms-gateway/scripts/genre-consolidation.sh`; results in `docs/arqsoft/raw/stories/41/<date>-<sha>/` |
| Demonstration runs of 30 December 2026 | `docs/arqsoft/raw/stories/41/2026-12-30-68a3d16/`, `docs/arqsoft/raw/stories/41/2026-12-30-7f75b3c/` (deployed code) |

### 5.1 Results on `7f75b3c`

| Case | Answer | Outcome |
|---|---|---|
| Same source and target genre | `400` in 0.2 s | No saga |
| Unknown target genre `Poesia-41` | `409` in 1.4 s, `COMPENSATED` at `ConsolidateGenre` | Nothing changed |
| Happy path `Romance` → `Thriller` | `200` in 3.2 s, `COMPLETED` | Books: `Romance` 200 → 0, `Thriller` 201 → 401; reader interests: `Romance` 100 → 0, `Thriller` 100 → 200; genre `Romance` removed |
| Compensation `Infantil` → `Fantasia`, writes to `reader_genre_interest` failing | `202`, then `COMPENSATED` at `RevertGenreConsolidation` after 7 s | 203 books moved and moved back; all counts equal to the counts before; failure reason `injected fault on reader_genre_interest` |

Acceptance of #41: met. In the run on `68a3d16` every request answered `202` after the wait of 5 s, also when the outcome was known within 1 s; commit `7f75b3c` corrects this (section 6).

The first run on `4d92188` paused the participant database. Swarm then stopped the participant replicas, because their health check failed; the shutdown interrupted the handler, the participant answered `CommandFailed`, and the saga compensated. The command went back to the queue and the other replica applied it after the database returned. Commit `dad423d` requeues an interrupted command and sends no reply. Since then a paused database only delays the command, so the demonstration makes the participant step fail with a statement-level trigger that raises an error on the written table. In that run the saga `5f8ce5f8` was `COMPENSATED` at 05:06:37 and lms-readers committed `GenreInterestReplaced` at 05:06:52, so the reader interests moved although the books were moved back.

## 6. Known limits

- Up to `68a3d16` the outcome wait of the process API never saw the end of a saga: with `spring.jpa.open-in-view` enabled, the request-scoped persistence context returned the saga that the wait had read first. Commit `7f75b3c` disables open-in-view in lms-library-process; `GenreConsolidationSagaIntegrationTest.ensureOutcomeKnownWithinTheWaitIsAnsweredWithConflict` covers it.

- A failure of `FinalizeGenreMerge` or of `RevertGenreConsolidation` after its retries is logged and leaves the saga in `STARTED` or `COMPENSATING`; it needs manual recovery. Both steps are idempotent, so a resend is safe.
- Only lms-readers reports technical failures with `CommandFailed`. When lms-books fails a command 3 times, the command goes to `books.genres.dlq` and the operation stays `202` until an operator acts.
- While lms-readers is stopped, `ReplaceGenreInterest` waits in its queue; the operation stays `202` and resumes after recovery (risk R3 of the ADD), with no time-out compensation.
- The moved ISBNs are kept in the saga data so that the revert can restore exactly those books; a book reclassified by a librarian during the window is left in its new genre.
- No isolation between sagas: two consolidations that share a genre are serialized only by the `MERGED` check of step 1.
