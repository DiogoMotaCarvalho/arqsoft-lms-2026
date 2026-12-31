# Lost copy saga (issue #43)

Author: diogo. Rubric item: ARQSOFT 2.2 (the group has one student, who implements the stories of Students A, B and C).

This document describes how a librarian reports, with one request, the loss of the copy of an active lending, and how `lms-library-process` orchestrates the steps in lms-lendings, lms-books and lms-readers (ADR 0007). The saga reuses the framework of #41 (`docs/arqsoft/saga-41-genre-consolidation.md` §4) without changes to it. The sequence view is `docs/arqsoft/views/seq-43-lost-copy.png`. Messaging conventions follow `docs/arqsoft/messaging.md`.

## 1. Process API

| Request | Role | Answer |
|---|---|---|
| `POST /api/v1/lendings/{year}/{seq}/loss` (no body) | `LIBRARIAN` | `200` saga completed; `409` saga rejected or compensated (with `failureReason`); `202` with `Location: /api/v1/operations/{sagaId}` when no outcome is known after 5 s; `400` when `{year}` or `{seq}` is not a number; `403` for other roles |
| `GET /api/v1/operations/{id}` | any authenticated user | `200` with the operation, `404` when unknown |

The lending number has the form `year/seq`, as in the v1 path `GET /api/lendings/{year}/{seq}` of lms-lendings. The gateway already routes `/api/v1/**` to `lms-library-process`.

Body of a completed operation (`OperationView`):

```json
{
  "operationId": "1f0c…",
  "type": "LostCopy",
  "status": "COMPLETED",
  "step": "BlockReader",
  "result": {"lendingNumber": "2025/7", "copyId": "9782826012092-1",
             "isbn": "9782826012092", "readerNumber": "2025/3"},
  "failureReason": null
}
```

## 2. Steps and compensation

```mermaid
sequenceDiagram
  participant P as lms-library-process
  participant L as lms-lendings
  participant B as lms-books
  participant R as lms-readers
  P->>L: CloseLendingAsLost
  alt lending unknown or not active
    L-->>P: CommandRejected
    Note over P: COMPENSATED, 409
  else closed
    L-->>P: LendingClosedAsLost {copyId, readerNumber}
    P->>B: MarkCopyLost
    alt copy unknown or already lost
      B-->>P: CommandRejected
      P->>L: ReopenLending
      L-->>P: LendingReopened
      Note over P: COMPENSATED, 409
    else marked
      B-->>P: CopyMarkedLost
      B--)L: books.copy.status-changed (LOST)
      P->>R: BlockReader
      alt blocked (or already blocked)
        R-->>P: ReaderBlocked
        R--)L: readers.reader.status-changed (BLOCKED)
        Note over P: COMPLETED, 200
      else rejected (closed or unknown reader) or fails 3 times
        R-->>P: CommandRejected / CommandFailed
        P->>B: RestoreLostCopy
        B-->>P: LostCopyRestored
        P->>L: ReopenLending
        L-->>P: LendingReopened
        Note over P: COMPENSATED, 409
      end
    end
  end
```

| Step | Data owner | Local transaction | Compensation |
|---|---|---|---|
| `CloseLendingAsLost` | lms-lendings | Accepts only an active lending (no return date); sets the return date to today and the outcome to `LOST`; keeps the reader number, the copy id and the ISBN of the lending | `ReopenLending` |
| `MarkCopyLost` | lms-books | Accepts a copy that is not `LOST`; sets the status `LOST`, so the copy cannot be lent; publishes `CopyStatusChanged` | `RestoreLostCopy` |
| `BlockReader` | lms-readers | Moves an `ACTIVE` membership to `BLOCKED` and publishes `ReaderStatusChanged`; confirms a membership that is already `BLOCKED`; rejects a `CLOSED` membership or an unknown reader | none (last step) |
| `RestoreLostCopy` | lms-books | Moves a `LOST` copy back to `LENT` and publishes `CopyStatusChanged`; confirms a copy that is not lost | — |
| `ReopenLending` | lms-lendings | Clears the return date and the `LOST` outcome; confirms a lending that is already active | — |

The reader replica of lms-lendings consumes `ReaderStatusChanged` (queue `lendings.replicas`, routing key `readers.reader.*`), and `LendingServiceImpl` refuses a new lending when the replica is not `ACTIVE` (`LendingForbiddenException`). The copy replica consumes `CopyStatusChanged` and no longer offers the lost copy.

The lending keeps its reader number, copy id and ISBN after the loss; `GET /api/lendings/{year}/{seq}` shows `returnedDate` and the new field `outcome: "LOST"`, and the `_links.reader` and `_links.book` of the lending. This is the reader–lending–copy history of user story 3.

## 3. Messages

All commands and replies go through `lms.commands` and the outbox of the sender; the correlation id is the saga id. Each participant consumes the commands of this saga in its own queue with a dead-letter queue (`MessagingConfig.consumerQueue`).

| Message | Routing key | Sender → consumer queue | Payload |
|---|---|---|---|
| `CloseLendingAsLost`, `ReopenLending` | `lendings.lending.close-as-lost`, `lendings.lending.reopen` | process → `lendings.losses` | `lendingNumber` |
| `MarkCopyLost`, `RestoreLostCopy` | `books.copy.mark-lost`, `books.copy.restore-lost` | process → `books.copy-losses` | `copyId` |
| `BlockReader` | `readers.reader.block` | process → `readers.blocks` | `readerNumber` |
| `LendingClosedAsLost`, `LendingReopened` | `process.replies` | lms-lendings → `process.replies` | `lendingNumber`, `copyId`, `isbn`, `readerNumber` |
| `CopyMarkedLost`, `LostCopyRestored` | `process.replies` | lms-books → `process.replies` | `copyId` |
| `ReaderBlocked` | `process.replies` | lms-readers → `process.replies` | `readerNumber` |
| `CommandRejected` | `process.replies` | data owner → `process.replies` | `command`, `reason` |
| `CommandFailed` | `process.replies` | lms-readers (`CommandFailureRecoverer`) → `process.replies` | `command`, `reason` (the handler failed 3 times; the command also goes to `readers.blocks.dlq`) |

Events on `lms.events`:

| Event | Routing key | Payload | Published when |
|---|---|---|---|
| `CopyStatusChanged` | `books.copy.status-changed` | `copyId`, `isbn`, `title`, `status`, `version` | `MarkCopyLost` (`LOST`) and `RestoreLostCopy` (`LENT`) |
| `ReaderStatusChanged` | `readers.reader.status-changed` | `readerNumber`, `userId`, `fullName`, `phoneNumber`, `status`, `version` | `BlockReader` on an active reader |

## 4. Contracts

The pacts follow `docs/arqsoft/contracts.md`. `lms-library-process` becomes a sixth pacticipant in `infra/contracts/arq-pacts.sh` (consumer, provider and `can-i-deploy`).

| Interaction | Consumer → provider | Consumer test | Provider code under test |
|---|---|---|---|
| `a CloseLendingAsLost command`, `a ReopenLending command` | lms-lendings → lms-library-process | `LostLendingCommandsContractTest` (real `LostLendingCommandsListener`) | `LostCopySaga` with a real `SagaMessaging` and `Outbox` (`LibraryProcessMessages`) |
| `a MarkCopyLost command`, `a RestoreLostCopy command` | lms-books → lms-library-process | `CopyLossCommandsContractTest` | idem |
| `a BlockReader command` | lms-readers → lms-library-process | `ReaderBlockCommandsContractTest` | idem |
| `a LendingClosedAsLost reply`, `a LendingReopened reply`, `a CommandRejected reply to CloseLendingAsLost` | lms-library-process → lms-lendings | `LostLendingRepliesContractTest` (real `SagaReplyListener`, `SagaReplyDispatcher` and `LostCopySaga`) | `LostLendingServiceImpl` (`LendingsMessages`) |
| `a CopyMarkedLost reply`, `a LostCopyRestored reply` | lms-library-process → lms-books | `CopyRepliesContractTest` | `CopyLossServiceImpl` (`BooksMessages`) |
| `a ReaderBlocked reply` | lms-library-process → lms-readers | `ReaderRepliesContractTest` | `ReaderBlockServiceImpl` (`ReadersMessages`) |
| `a ReaderStatusChanged event` | lms-lendings → lms-readers | `ReaderEventsContractTest` (real `ReplicaEventsListener`) | `ReaderBlockServiceImpl` |
| `a report of the loss of the copy of an active lending` (200), `… of a returned lending` (409) | lms-gateway → lms-library-process (HTTP) | `LibraryProcessApiContractTest` (real gateway) | `LostCopyController` (`LibraryProcessContractTest`, saga and awaiter stubbed by provider state) |

## 5. Evidence

| Item | Location |
|---|---|
| Orchestrator: happy path, rejection, both compensations, ignored replies and failures, failed compensation step (unit) | `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/lostcopy/services/LostCopySagaTest.java` |
| Process API: 200, 409, 202 + `Location`, 400, 403 | `…/lostcopy/api/LostCopyControllerTest.java` |
| Orchestrator against PostgreSQL and RabbitMQ | `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/messaging/LostCopySagaIntegrationTest.java` |
| lms-lendings: domain rules of the loss and the reopening, handler, and component test with the blocked reader refused a new lending | `services/lms-lendings/src/test/java/pt/psoft/g1/psoftg1/lendingmanagement/model/LendingTest.java`, `…/lendingmanagement/services/LostLendingServiceImplTest.java`, `…/messaging/LostLendingIntegrationTest.java` |
| lms-books: domain rules of the copy, handler, component test | `services/lms-books/src/test/java/pt/psoft/g1/psoftg1/bookmanagement/model/BookCopyTest.java`, `…/bookmanagement/services/CopyLossServiceImplTest.java`, `…/messaging/CopyLossIntegrationTest.java` |
| lms-readers: handler, component test | `services/lms-readers/src/test/java/pt/psoft/g1/psoftg1/readermanagement/services/ReaderBlockServiceImplTest.java`, `…/messaging/ReaderBlockIntegrationTest.java` |
| Contracts | `services/*/src/test/java/pt/psoft/g1/psoftg1/contracts/` (§4); pact files in `services/*/src/test/resources/pacts/` |
| System-level demonstration on `lms-arq`: rejection, happy path with a refused new lending and the history, compensation with the writes to `reader_details` failing | `services/lms-gateway/scripts/lost-copy.sh`; results in `docs/arqsoft/raw/stories/43/<date>-<sha>/` |
| Demonstration runs of 30 December 2026 | `docs/arqsoft/raw/stories/43/2026-12-30-68a3d16/`, `docs/arqsoft/raw/stories/43/2026-12-30-7f75b3c/` (deployed code) |

Run of `./mvnw verify` on `child/43` (Testcontainers PostgreSQL and RabbitMQ): lms-library-process 92, lms-lendings 288, lms-books 150, lms-readers 116, lms-gateway 53 tests, no failure. After the merge of `main` with #41, #42 and #44: lms-library-process 130, lms-books 162, lms-readers 136, lms-lendings 311, lms-gateway 53 tests, no failure. A RabbitMQ Testcontainer sometimes did not start within 60 s while other containers ran on the same host; the affected class (`GenreConsolidationIntegrationTest`, `ReadModelIntegrationTest`) then passed when run again alone. lms-books keeps its ODSOFT gates: PMD 128 and Checkstyle 201 violations (unchanged), PIT mutation score 74 % (threshold 70 %).

### 5.1 Results on `7f75b3c`

| Case | Answer | Outcome |
|---|---|---|
| Loss of the returned lending `2025/1` | `409` in 0.9 s, `COMPENSATED` at `CloseLendingAsLost`, `Lending 2025/1 is not active` | Nothing changed |
| Loss of the active lending `2026/38` | `200` in 2.2 s, `COMPLETED` | Lending `LOST` with return date; copy `9782722203402-1` `LOST` in lms-books and in the copy replica; reader `2026/5` `BLOCKED` in lms-readers and in the reader replica; new lending `403`; the history shows outcome `LOST` |
| Loss of `2026/39` with the writes to `reader_details` failing | `202`, then `COMPENSATED` at `ReopenLending` after 7 s | Lending `ACTIVE`, copy `LENT` in both places, reader `ACTIVE`; failure reason `injected fault on reader_details` |

Acceptance of #43: met.

The first run on `4d92188` paused the participant database. Swarm then stopped the participant replicas, because their health check failed; the shutdown interrupted the handler, the participant answered `CommandFailed`, and the saga compensated. The command went back to the queue and the other replica applied it after the database returned. Commit `dad423d` requeues an interrupted command and sends no reply. Since then a paused database only delays the command, so the demonstration makes the participant step fail with a statement-level trigger that raises an error on the written table. In that run the saga `97349b7c` was `COMPENSATED` at 05:12:55 and `ReaderBlocked` was committed at 05:13:10, so reader `2025/98` stayed `BLOCKED` after the compensation.

## 6. Decisions

| Decision | Alternative | Reason |
|---|---|---|
| The lost lending is closed: return date = day of the loss, outcome `LOST` | Keep the lending open with only an outcome | Every rule of lms-lendings that reads "active" (no return date) already excludes the lending: no return, no renewal, no overdue notification, no count in the outstanding lendings of the reader |
| The orchestrator learns the copy and the reader from the reply of step 1 | The client sends them in the request | lms-lendings owns the reader–lending–copy link; the request cannot contradict it |
| `BlockReader` confirms an already blocked reader | Reject it | A reader who loses a second copy is already blocked; a rejection would compensate a correct loss |
| `RestoreLostCopy` sets the copy back to `LENT` | Store and restore the previous status | The copy of an active lending is `LENT`; a copy marked lost from `AVAILABLE` (replica lag) is restored to `LENT`, which matches the reopened lending |
| `ReopenLending` and `RestoreLostCopy` confirm a target that is already in the restored state | Reject | Compensation steps must be idempotent and must not fail on a repeated delivery |
| No new lending event for the loss | Publish `LendingClosedAsLost` on `lms.events` | No consumer needs it in this issue: lms-books learns the loss from `MarkCopyLost`, and the replicas of lms-lendings learn it from `CopyStatusChanged` and `ReaderStatusChanged` |
| Unblocking a reader is out of scope | — | Stated by the specification |

## 7. Known limits

- A failure of `RestoreLostCopy` or `ReopenLending` is logged and leaves the saga in `COMPENSATING`; it needs manual recovery. Both steps are idempotent, so a resend is safe.
- Only lms-readers reports technical failures with `CommandFailed`. When lms-lendings or lms-books fails a command 3 times, the command goes to `lendings.losses.dlq` or `books.copy-losses.dlq` and the operation stays `202` until an operator acts.
- Between steps 1 and 3 the lending is already closed and the copy can already be lost, but the reader can still borrow; this soft state lasts for the time of the saga (ADR 0007).
- The `outcome` column of `lending` is created by `ddl-auto=update`; older lendings have no outcome.
- Two loss reports of the same lending are serialized by step 1: the second one is rejected because the lending is no longer active.

## 8. Run on lms-arq

The demonstration needs the `lms-arq` stack with the images of this branch. The seeded lendings are all returned, so the script creates two active lendings through `POST /api/lendings` for readers without an outstanding lending, then runs the three cases:

```sh
services/lms-gateway/scripts/arq-stack.sh build
services/lms-gateway/scripts/arq-stack.sh deploy
services/lms-gateway/scripts/seed.sh
services/lms-gateway/scripts/lost-copy.sh
```
