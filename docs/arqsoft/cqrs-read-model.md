# CQRS read model in MongoDB (issue #40)

This document describes the read side of lms-lendings (ADR 0008). Commands change the PostgreSQL write model. A projection consumes domain events (ADR 0005, `docs/arqsoft/messaging.md`) and writes denormalized documents to the MongoDB database `lendings`. Three reports read only from MongoDB. The gateway serves them at the paths of the monolith with the same response shape.

## 1. Reports

| Path (gateway, unchanged) | Role | Result | Query on `lending_facts` |
|---|---|---|---|
| `GET /api/books/top5` | LIBRARIAN | `{items:[{bookView:{title,authors,genre,description,isbn,_links:{self}},lendingCount}]}`, at most 5 | `startDate` after today − 1 year, group by `isbn`, count, sort by count descending |
| `GET /api/genres/lendingsPerMonthLastTwelveMonths` | LIBRARIAN | `{items:[{year,month,lendingsCount:[{genre,value}]}]}`; 404 when empty | `startDate` in [today − 12 months, today], `genre` known, group by genre, year, month, count |
| `GET /api/genres/lendingsAverageDurationPerMonth?startDate&endDate` | LIBRARIAN | `{items:[{year,month,durationAverages:[{genre,value}]}]}`; 400 for a malformed or inverted period; 404 when empty | `startDate` in the period, returned lendings only, group by genre, year, month, average of `durationInDays` |

The filters, the grouping, the ordering (year, month, genre) and the error statuses follow the monolith queries (`GenreRepoCustomImpl`, `SpringDataBookRepository.findTop5BooksLent`). The `_links` of a book in the top 5 holds only `self`: author numbers are not part of any event that lms-lendings consumes.

## 2. Documents

| Collection | Key | Fields | Written by |
|---|---|---|---|
| `lending_facts` | `lendingNumber` | `isbn`, `title`, `genre`, `authors`, `description`, `startDate`, `startYear`, `startMonth`, `returnedDate`, `durationInDays`, `sourceOccurredAt`, `projectedAt` | lending events, book events, genre merges, rebuild |
| `book_catalogue` | `isbn` | `title`, `genre`, `authors`, `description`, `sourceVersion` | copy events, book events, genre merges |

`lending_facts` holds one document per lending, already joined with its book. Each report is one aggregation pipeline (`$match`, `$group`, `$sort`) over this single collection, so no query joins data at read time. Indexes exist on `isbn`, `genre` and `startDate`.

The specification suggests one projection document per report. Pre-aggregated counters per report were rejected: a `$inc` is not idempotent when a message is delivered again after the MongoDB write and before the `processed_message` commit in PostgreSQL, a counter cannot slide the one-year window of the top 5, and a genre merge would have to move partial sums. A fact per lending is written with set semantics, so a repeated message gives the same document.

## 3. Projection

```mermaid
flowchart LR
  LW[lms-lendings write side<br/>PostgreSQL + outbox] -- lendings.lending.* --> E((lms.events))
  BK[lms-books] -- books.copy.*, books.book.*, books.genre.merged --> E
  E -- lendings.lending.*, books.copy.*, books.book.*, books.genre.* --> Q[lendings.reports]
  Q --> L[ReportEventsListener<br/>IdempotentConsumer] --> P[ReportProjection] --> M[(MongoDB lendings)]
  M --> R[ReportController] --> G[lms-gateway]
```

| Message type | Effect |
|---|---|
| `LendingCreated`, `LendingRenewed`, `LendingReturned`, `LendingOverdue` | Create the fact if it is unknown and describe it from the catalogue; set `returnedDate` and `durationInDays` when the payload has a return date (a later event without one does not clear it); record `sourceOccurredAt` and `projectedAt` |
| `CopyCreated`, `CopyStatusChanged` | Create the catalogue entry with the title if the ISBN is unknown; refresh the facts of the ISBN |
| `BookCreated`, `BookUpdated` | Set title, genre, authors and description of the entry unless the payload version is older; refresh the facts of the ISBN |
| `GenreMerged` | Move every entry and fact of `sourceGenre` to `targetGenre` (#41) |

The queue `lendings.reports` follows the conventions of #39: durable, dead-letter queue `lendings.reports.dlq`, three attempts, `processed_message` for the message id. Events may arrive in any order across publishers: a lending of a book that is not yet described keeps a null genre, is counted in the top 5, and is left out of the genre reports until the book event arrives, as the inner join of the monolith does.

The payloads of `BookCreated`/`BookUpdated` (`isbn`, `title`, `genre`, `authors`, `description`, `version`, routing key `books.book.created|updated`) and of `GenreMerged` (`sourceGenre`, `targetGenre`, routing key `books.genre.merged`) are the contracts expected by this consumer. The contract tests of #44 pin both payloads.

Since #41 (commit `5d7d9d2`) lms-books publishes `BookCreated` and `BookUpdated` through its outbox. The books of the `bootstrap` profile are inserted without events, so their lendings keep a null genre and are left out of the genre reports.

## 4. Staleness

Staleness is the time from the commit of the source change to its visibility in a report.

- **In the service.** The timer `lms.reports.staleness` (Prometheus `lms_reports_staleness_seconds`, with histogram buckets) records `projectedAt − occurredAt` for each lending event. `occurredAt` is set when the outbox row is written in the business transaction.
- **End to end.** `services/lms-gateway/scripts/cqrs-staleness.py` creates a lending through the gateway, polls `GET /api/books/top5` every 20 ms until the count of the book grows by one, and returns the lending. It records the time from the 201 response (the write has committed) and, as an upper bound, from the request start. Results go to `performance/results/arq-cqrs-staleness/<YYYY-MM-DD>T<HHMM>Z-<short-sha>/` (`staleness.csv`, `summary.json` with min, p50, p95, max and mean). The end-to-end value includes the outbox poll delay (`lms.messaging.outbox.poll-delay-ms=500`), the broker hop and the projection write; the poll delay bounds it from below for most rounds.

Run, with lms-arq deployed (`services/lms-gateway/scripts/arq-stack.sh deploy`):

```sh
STALENESS_ROUNDS=30 python3 services/lms-gateway/scripts/cqrs-staleness.py
```

## 5. Rebuild

The facts can be rebuilt from the write model at any time:

1. `POST /api/lendings/read-model/rebuild` with an ADMIN token, or start lms-lendings with `lms.read-model.rebuild-on-start=true` (`LMS_READ_MODEL_REBUILD_ON_START`, enabled in lms-arq through `ARQ_READ_MODEL_REBUILD`, default `true`). The startup rebuild runs after the seeders, so seeded lendings that were never published as events reach the reports.
2. `ReadModelRebuilder` reads every lending of PostgreSQL, deletes `lending_facts`, and writes one fact per lending, described from `book_catalogue` and, without a catalogue entry, with the title kept on the lending.
3. The catalogue is not rebuilt from lms-lendings: it belongs to lms-books. To rebuild it, lms-books replays its book events (not available yet); copy events also restore the titles.

A lending committed between the read of the write model and the deletion of the facts is missing until its next event; a rebuild should run when no lending is being created. The response gives the number of rebuilt lendings.

## 6. Configuration

| Setting | Value in lms-arq |
|---|---|
| `spring.mongodb.host`, `.database`, `.username`, `.authentication-database` | `lendings-mongo`, `lendings`, `lms`, `admin` |
| `spring.mongodb.password` | Swarm secret `lms-arq-mongo-password`, file `spring.mongodb.password` read by `configtree` |
| `spring.data.mongodb.auto-index-creation` | `true` |
| `lms.read-model.rebuild-on-start` | `true` (from `ARQ_READ_MODEL_REBUILD`) |

## 7. Evidence

| Item | Location |
|---|---|
| Projection: denormalization, out-of-order book event, return, repeated event, genre merge, older version, staleness timer (unit) | `services/lms-lendings/src/test/java/pt/psoft/g1/psoftg1/reportmanagement/services/ReportProjectionTest.java` |
| Dispatch of each message type (unit) | `.../reportmanagement/infrastructure/messaging/ReportEventsListenerTest.java` |
| Report windows, grouping by month, 400 and 404 (unit) | `.../reportmanagement/services/ReportServiceTest.java` |
| Rebuild from the write model (unit) | `.../reportmanagement/services/ReadModelRebuilderTest.java`, `ReadModelStartupRebuildTest.java` |
| Paths, response shape, roles (MockMvc) | `.../reportmanagement/api/ReportControllerIntegrationTest.java` |
| Lending to report through RabbitMQ only, genre merge, rebuild, MongoDB aggregations (Testcontainers PostgreSQL, RabbitMQ, MongoDB) | `.../reportmanagement/ReadModelIntegrationTest.java` |
| Gateway routes | `services/lms-gateway/src/test/java/pt/psoft/g1/psoftg1/routing/LegacyPathRoutingTest.java` |
| Staleness in lms-arq | `performance/results/arq-cqrs-staleness/2026-12-30T0503Z-81c4c93/` (images `4d92188`), `performance/results/arq-cqrs-staleness/2026-12-30T0612Z-68a3d16/`, `performance/results/arq-cqrs-staleness/2026-12-30T0639Z-7f75b3c/` |
| Genre reports with data | `genre-reports.txt` and `genre-rounds/` in each staleness folder |

### 7.1 Results

End-to-end staleness, 30 rounds each, time from the `201` of `POST /api/lendings` to the visible count in `GET /api/books/top5`, all rounds visible:

| Run | min | p50 | p95 | max | mean |
|---|---|---|---|---|---|
| `81c4c93` (images `4d92188`) | 346 ms | 470 ms | 492 ms | 505 ms | 466 ms |
| `68a3d16` | 69 ms | 444 ms | 1,315 ms | 1,345 ms | 480 ms |
| `7f75b3c` | 318 ms | 471 ms | 494 ms | 496 ms | 464 ms |

The median is near the outbox poll delay of 500 ms, as section 4 expects. In the run on `68a3d16` two rounds took about 1.3 s; that run shared the host with other workloads (`docker-ps.txt`), so the tail is not a capacity result.

Genre reports: after the 30 rounds on the default book `9789720706386` (a `bootstrap` book), `GET /api/genres/lendingsPerMonthLastTwelveMonths` and `GET /api/genres/lendingsAverageDurationPerMonth` answer `404`. After three lendings of `9781000009996`, a book that `seed.sh` created through the API, both answer `200` with the genre `Thriller`. Acceptance of #40: met for the books that lms-books announces; the `bootstrap` books stay without a genre (section 8).

## 8. Known limits

- The books of the `bootstrap` profile of lms-books have no `BookCreated` event, so their lendings have no genre in the read model and are not in the genre reports. lms-books cannot replay its book events. The top 5 is complete without the genre.
- MongoDB writes are outside the PostgreSQL transaction of the idempotent consumer. A failure between the two repeats the message; set-based writes make the repetition harmless.
- One MongoDB instance on one host (ADR 0008, R5). If it stops, the reports fail and the projection sends its messages to `lendings.reports.dlq` after three attempts; lendings continue. After MongoDB returns, a rebuild restores the facts; the dead-lettered book events must be moved back to the queue.
- The rebuild is not atomic with concurrent writes (section 5).

## 9. Critical evaluation

### 9.1 Result against the driver

The measured staleness (p50 444–471 ms, §7.1) is far below the 5 s bound of add.md §7 (rule 4), and the outbox poll delay of 500 ms is its dominant term. The read model therefore meets its purpose: reports across lendings, copies and books without joins across services. It does not address QS-PERF-02, which concerns single-context book reads (add.md D6.3).

### 9.2 Conditions of applicability

- The design fits reports that tolerate a lag of about 0.5 s. A report used to take an immediate decision (for example, a check of the current lendings of a reader) must read the write model instead.
- The projection is complete only for books that have published a `BookCreated` event (§8). The genre reports are therefore correct for the data created through the API, and incomplete for the `bootstrap` data.
- The rebuild (§5) is safe only without concurrent lendings. It is a maintenance operation, not a recovery during load.

### 9.3 Validated improvement

The projection and the copy replica shared one idempotency key per message, so the first listener made the second skip the event. Commit `48d2ee5` records the projection messages under `lendings.reports:<message id>`. The ordering check after the fix showed no inconsistent copy in two bursts of 200 pairs (`docs/arqsoft/raw/39-messaging/2026-12-30-48d2ee5-ordering/`).

### 9.4 Revisit conditions

| Condition | Decision to revisit |
|---|---|
| Staleness p95 above 5 s | Lower the outbox poll delay or relay on commit (ADR 0006) |
| Genre reports must include the `bootstrap` books | Add a replay of book events to lms-books (§5, step 3) |
| Reports must survive a MongoDB failure | A MongoDB replica set; today one instance (ADR 0008, R5) |
| Report queries become a load hot path | Measure them: the load workload of #45 does not call the reports (performance.md §5.4, row CQRS) |
