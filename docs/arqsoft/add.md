# Attribute-Driven Design of the Decomposition

This document records the Attribute-Driven Design (ADD) process that leads from the monolith baseline to the microservice architecture of ARQSOFT Project 2 (rubric criteria 1.1 and 1.2). Each iteration states its drivers, the element it decomposes, the design concepts it considers, the elements it instantiates and an evaluation against the drivers. The document also compares the rejected decomposition alternatives, justifies the scope of the progressive migration and lists the residual risks.

Inputs:

- Quality scenarios and driver priority: `docs/arqsoft/quality-scenarios.md` (scenario identifiers QS-…, C-API-LED; priority in §3).
- Assessment of the baseline: `docs/arqsoft/assessment.md` (findings B1–B9, failure propagation §3, deployment coupling §4).
- Architectural decision records: ADR 0003 (Strangler Fig), 0004 (decomposition and database per service), 0005 (message broker and events), 0006 (transactional outbox), 0007 (orchestrated saga), 0008 (CQRS and MongoDB read model), 0009 (API-led connectivity), in `docs/adr/`.
- Views: `docs/arqsoft/views/README.md`: C4 L1 (`c4-l1-context.png`), C4 L2 (`c4-l2-containers.png`), C4 L3 (`c4-l3-lms-lendings.png`, `c4-l3-lms-library-process.png`), saga sequences (`seq-41-genre-consolidation.png`, `seq-42-membership-closure.png`, `seq-43-lost-copy.png`), event and command flows (`flow-events.png`, `flow-commands.png`) and deployment (`deployment-lms-arq.png`).
- Pattern complementarity and combined limits: `docs/arqsoft/patterns.md`.

Code references point to commit `fb7bae6` unless stated otherwise. The abbreviation `…/` stands for `monolith/src/main/java/pt/psoft/g1/psoftg1/`. Y is the capacity knee defined in quality-scenarios §1.2; it is used as a symbol until its measured value is recorded.

## 1. Drivers

| Kind | Driver | Source |
|---|---|---|
| Quality attribute (rank 1) | ASR-AVAIL: QS-AVAIL-01, QS-AVAIL-02, QS-AVAIL-03 | quality-scenarios §2.2 |
| Quality attribute (rank 2) | ASR-PERF: QS-PERF-01, QS-PERF-02 | quality-scenarios §2.1 |
| Quality attribute (rank 3) | ASR-COMPAT: QS-COMPAT-01, QS-COMPAT-02, QS-COMPAT-03 | quality-scenarios §2.4 |
| Quality attribute (rank 4) | ASR-ELAST: QS-ELAST-01, QS-ELAST-02 | quality-scenarios §2.3 |
| Constraint (rank 5) | C-API-LED: experience, process and system API layers | quality-scenarios §2.5 |
| Constraint | Progressive migration (Strangler Fig); full feature replication not required | Project statement, rubric notes |
| Constraint | Supplied services lms-books and lms-authnusers are reused | Project statement |
| Constraint | One Docker Swarm host (stand-in host) for every environment | ADR 0001, ADR 0002 |
| Functional | #41 genre consolidation, #42 membership closure, #43 lost book copy | quality-scenarios §1.6 |
| Concern | Data ownership after the split of `Reader`/`User`, `Lending`→`Book`, `ReaderDetails`→`Genre` | assessment §4 |

The iterations follow the priority of quality-scenarios §3. Availability and performance come first because they fix the service boundaries and the deployment model.

## 2. Iteration 1: System-Level Decomposition and API-Led Layers

**Goal.** Decompose the system into deployables and assign each to an API-led layer.

**Element decomposed.** The whole system: the monolith (`monolith/`) and the supplied services (`services/lms-books`, `services/lms-authnusers`).

**Drivers.** QS-AVAIL-01, QS-AVAIL-03, QS-PERF-01, QS-PERF-02, C-API-LED, the Strangler Fig constraint.

### 2.1 Design Concepts Considered

| Concept | Considered for | Outcome |
|---|---|---|
| Decomposition by bounded context | Service boundaries | Selected (ADR 0004). See §8 for the comparison. |
| Decomposition by module (one service per top-level package) | Service boundaries | Rejected (§8). |
| One circulation service (readers and lendings together) | Service boundaries | Rejected (§8). |
| Strangler Fig with a routing façade | Migration | Selected (ADR 0003). |
| Big-bang rewrite | Migration | Rejected: violates the progressive migration constraint and leaves no working baseline during the migration. |
| API-led connectivity (experience, process, system) | Layering | Selected (ADR 0009). |
| Backend for frontend per client | Experience layer | Rejected: the system has one client type (REST clients of the monolith). One gateway suffices. |

### 2.2 Bounded Contexts in the Monolith

The import analysis of assessment §4.1 and the JPA relations of assessment §4 give four contexts.

| Context | Monolith packages | Evidence of cohesion | Cross-context references |
|---|---|---|---|
| Catalogue | `bookmanagement`, `authormanagement`, `genremanagement` | `author ↔ book`, `book ↔ genre` cycles (assessment §4.1); `Book` → `Genre`, `Author` (`…/bookmanagement/model/Book.java:43,45`) | None outgoing except `book → lending` and `book → reader` from reporting queries (B8) |
| Identity | `usermanagement`, `auth` | `auth` imports only `user` (assessment §4.1) | `Reader extends User` (`…/usermanagement/model/Reader.java:6`) |
| Readers | `readermanagement` | `ReaderDetails` aggregate | `ReaderDetails` → `Reader` (`…/readermanagement/model/ReaderDetails.java:29`), → `Genre` (`ReaderDetails.java:45`) |
| Circulation | `lendingmanagement` | `Lending` aggregate, fines, policies | `Lending` → `Book`, `ReaderDetails` (`…/lendingmanagement/model/Lending.java:68-75`) |
| Notifications | `notificationmanagement` | Depends only on `lending` (assessment §4.1) | Listens to `LendingEvent` (`…/notificationmanagement/services/LendingEventListener.java:30-31`) |

Catalogue and Identity already exist as the supplied services lms-books and lms-authnusers. The supplied lms-authnusers keeps the same `Reader extends User` hierarchy (`services/lms-authnusers/src/main/java/pt/psoft/g1/psoftg1/usermanagement/model/Reader.java:6`) and serves only accounts and authentication.

### 2.3 Instantiated Elements

| Layer | Deployable | Responsibility |
|---|---|---|
| Experience | `lms-gateway` (Spring Cloud Gateway) | Single entry point. Strangler routing: each path of the monolith is routed either to the monolith or to the system or process service that now owns it. The existing paths are served unchanged as version 1. |
| Process | `lms-library-process` | Orchestrates the multi-service user stories #41, #42, #43 |
| System | `lms-books` (supplied) | Books, authors, genres; book copies (iteration 2) |
| System | `lms-authnusers` (supplied) | Accounts, authentication |
| System | `lms-readers` (new, from `readermanagement`) | Reader details, membership status, genre interests |
| System | `lms-lendings` (new, from `lendingmanagement`) | Lendings, fines, lending policies |
| Legacy | `monolith` | Notifications; not yet migrated |

Single-service read and write paths (for example `GET /api/books/{isbn}`) go from the gateway directly to the system API that owns them. Only operations that compose several system services enter through the process API. This applies the resolution of the conflict "API-led layering against performance" of quality-scenarios §4: the hot paths of QS-PERF-01 have one hop more than the monolith (the gateway), not two.

### 2.4 Evaluation

| Driver | Status after iteration 1 | Reason |
|---|---|---|
| C-API-LED | Satisfied by design | Every deployable has exactly one layer; the three multi-service stories enter through `lms-library-process`. |
| QS-AVAIL-03 | Partially addressed | The shared process and the shared database of assessment §3.1 are split into one process per context. Failure isolation also depends on the interaction style (iteration 3) and on data ownership (iteration 2). |
| QS-PERF-01, QS-PERF-02 | Partially addressed | lms-books scales independently of lendings; the analytical joins (B8) no longer share a connection pool with the catalogue reads. Instance counts follow in iteration 5. |
| Strangler Fig | Satisfied by design | The gateway keeps the client-facing paths stable while ownership moves (ADR 0003). |
| QS-AVAIL-01, QS-AVAIL-02, QS-ELAST-* | Not yet addressed | Iteration 5. |

## 3. Iteration 2: Data Ownership, Book Copies, Reader/User Split and Replicas

**Goal.** Give each system service exclusive ownership of its data and replace every cross-context object reference by an identifier reference.

**Element decomposed.** The single PostgreSQL schema of the monolith (assessment §4, "One schema") and the cross-context references of §2.2.

**Drivers.** QS-AVAIL-03, QS-COMPAT-02, QS-ELAST-01, functional drivers #41, #42, #43.

### 3.1 Design Concepts Considered

| Concept | Outcome |
|---|---|
| Database per service | Selected (ADR 0004). A shared database would keep the single point of failure of assessment §3.2 and the schema coupling of assessment §4. |
| Shared database with one schema per service | Rejected: the database stays a single point of failure and a shared resource for the connection pools and buffers (B8). |
| Identifier references across services | Selected. |
| Local replica of data owned by another service, maintained from events | Selected for the data that a service needs to validate a command locally. |
| Synchronous query of the owner at use time | Rejected: it couples the availability of the caller to the availability of the owner (QS-AVAIL-03) and adds latency to `POST /api/lendings` (QS-PERF-02). |

### 3.2 Decisions

| Concern | Monolith | Decision | Reason |
|---|---|---|---|
| Book copy | No copy concept; `Lending` references `Book` (quality-scenarios §1.5) | New `BookCopy` aggregate in lms-books: copy id, isbn, status `AVAILABLE`/`LENT`/`LOST` | A copy is a physical item of the catalogue, and its life cycle (acquired, lost) is managed by the library catalogue. #43 needs a copy that becomes `LOST`. Placing it in lms-lendings would make lms-lendings the owner of inventory that exists without any lending. |
| Lending → book | `@ManyToOne Book` (`Lending.java:68`) | Lending holds `copyId` and `isbn` | Identifier reference; no foreign key across databases. |
| Lending → reader | `@ManyToOne ReaderDetails` (`Lending.java:74`) | Lending holds the reader number | Identifier reference. |
| Reader → user | `Reader extends User`; `ReaderDetails` `@OneToOne Reader` (`ReaderDetails.java:29`) | `ReaderDetails` in lms-readers holds `userId`; the account stays in lms-authnusers | Separates the account (credentials, enabled flag) from the library membership. #42 then disables the account in its owner and closes the membership in its owner. |
| Membership status | Not modelled | `ReaderDetails.status`: `ACTIVE`/`CLOSED`/`BLOCKED` | #42 needs `CLOSED`; #43 needs `BLOCKED`. |
| Reader → genres | `@ManyToMany Genre` (`ReaderDetails.java:45`) | Genre interests stored as genre ids | Identifier reference; #41 rewrites ids after a consolidation. |
| Copy availability in lms-lendings | Join at query time | Local replica of copy status in lms-lendings, updated from lms-books events | `POST /api/lendings` validates availability without a call to lms-books (QS-AVAIL-03, QS-PERF-02). |
| Reader status in lms-lendings | Join at query time | Local replica of reader status in lms-lendings, updated from lms-readers events | A lending for a `CLOSED` or `BLOCKED` reader is rejected locally. |
| Lending policies and fines | `lendingmanagement` | Stay with lms-lendings; Project 1 behaviour preserved | Same bounded context. |
| Reporting queries across contexts | B8 joins `lending`, `book`, `genre`, `reader_details` | Replaced by a read model (iteration 4) | No database contains all these tables after the split. |

### 3.3 Instantiated Elements

| Service | Database | Owned aggregates | Replicas held |
|---|---|---|---|
| lms-books | PostgreSQL | Book, Author, Genre, BookCopy | None |
| lms-authnusers | PostgreSQL | User | None |
| lms-readers | PostgreSQL | ReaderDetails | None (genre ids only) |
| lms-lendings | PostgreSQL (write side) | Lending, Fine, LendingPolicy | Copy availability, reader status |
| lms-library-process | PostgreSQL | Saga instances (iteration 3) | None |
| monolith | Its existing schema | Notification records | Data carried by lending events |

### 3.4 Evaluation

| Driver | Status | Reason |
|---|---|---|
| QS-AVAIL-03 | Addressed for data | The stop of one database affects only its owner (compare assessment §3.2). lms-lendings validates a lending with its replicas while lms-books or lms-readers is unavailable. |
| #41, #42, #43 | Enabled | Each step of each story now has exactly one data owner. The stories span several owners and therefore need coordination (iteration 3). |
| QS-COMPAT-02 | Supported | Services exchange ids and event payloads, not entity classes; additive fields do not break consumers. |
| New risk | Replicas are eventually consistent | A lending can be accepted for a copy that lms-books has just marked `LOST` (§10, R2). |

## 4. Iteration 3: Interaction Style

**Goal.** Define how services interact so that the stories of iteration 2 complete correctly without coupling the availability of the services.

**Element decomposed.** The connectors between the deployables of iteration 1.

**Drivers.** QS-AVAIL-03, QS-COMPAT-01, functional drivers #41, #42, #43.

### 4.1 Design Concepts Considered

| Concept | Outcome | Reason |
|---|---|---|
| Synchronous HTTP between services | Rejected for service-to-service traffic | A chain of synchronous calls fails when any callee fails, which repeats the failure propagation of the monolith across the network (QS-AVAIL-03). |
| Message broker (RabbitMQ) for all service-to-service traffic | Selected (ADR 0005) | Messages wait in the broker while a consumer is down. lms-books already uses RabbitMQ (`services/lms-books/pom.xml:159`, `services/lms-books/src/main/java/pt/psoft/g1/psoftg1/configuration/RabbitmqClientConfig.java:17-18`), so no new technology is introduced. |
| Events on a topic exchange | Selected | Exchange `lms.events`, routing key `<service>.<aggregate>.<event>`. Consumers bind by pattern; a new consumer does not change the publisher. |
| Commands and replies on a direct exchange | Selected | Exchange `lms.commands`. A check is a command validated by the data owner, for example `SuspendLending` is rejected by lms-lendings when the reader has active loans. The owner keeps its invariant; no service reads another service's data to decide. |
| Message envelope | Selected | `messageId`, `correlationId`, `type`, `version`, `occurredAt`, `payload`. `version` supports QS-COMPAT-03 for messages. |
| Dead-letter queue after 3 retries | Selected | A poison message does not block a queue. |
| Dual write (save, then publish) | Rejected | A crash between the commit and the publish loses the event, or a publish before the commit announces a change that never happened. |
| Transactional outbox with a scheduled poller | Selected (ADR 0006) | The event is written in the same transaction as the state change and published afterwards; delivery is at least once. |
| Idempotent consumers (`processed_message` table) | Selected | At-least-once delivery produces duplicates; the consumer records the `messageId` and ignores a repeat. |
| Two-phase commit across services | Rejected | Not supported by RabbitMQ with the selected databases; blocks participants while the coordinator is down. |
| Choreographed saga | Rejected | The three stories have ordered steps with compensations (#42: `SuspendLending` → `CloseMembership` → `DisableUser`). With choreography the order and the compensations are spread across four services and no element holds the state of the story. |
| Orchestrated saga with explicit compensation | Selected (ADR 0007) | `lms-library-process` holds the saga state in its own PostgreSQL and sends the commands in order. |

### 4.2 Sagas

| Story | Process endpoint | Steps (owner) | Compensation |
|---|---|---|---|
| #41 | `POST /api/v1/genres/{id}/consolidation` | `ConsolidateGenre`: mark the genre `MERGED` (soft state) and reassign its books (lms-books) → `ReplaceGenreInterest` (lms-readers) → `FinalizeGenreMerge` (lms-books) | `RevertGenreConsolidation`; the soft state allows a revert before finalization (`saga-41-genre-consolidation.md` §2). |
| #42 | `POST /api/v1/readers/{n}/membership-closure` | `SuspendLending` (lms-lendings, rejected when loans are active) → `CloseMembership` (lms-readers) → `DisableUser` (lms-authnusers) | `ReopenMembership`, then `ResumeLending`, in reverse order of the completed steps (`saga-42-membership-closure.md`). |
| #43 | `POST /api/v1/lendings/{n}/loss` | `CloseLendingAsLost` (lms-lendings) → `MarkCopyLost` (lms-books) → `BlockReader` (lms-readers) | `RestoreLostCopy`, then `ReopenLending`, in reverse order of the completed steps (`saga-43-lost-copy.md`). |

The process API waits up to 5 s for the outcome of the saga. It answers 200 when the saga completes and 409 when a step is rejected and the compensations finish. Otherwise it answers 202 with `Location: /api/v1/operations/{id}`, which the client polls. The 5 s bound equals the longest interval without a successful response accepted by QS-AVAIL-01, so that a client never waits longer than the availability scenarios allow.

### 4.3 Event Consumers

| Event (examples) | Publisher | Consumers |
|---|---|---|
| `books.copy.*` (status changes) | lms-books | lms-lendings (copy replica) |
| `readers.reader.*` (status changes) | lms-readers | lms-lendings (reader replica) |
| `lendings.lending.*` | lms-lendings | monolith (notifications), lms-lendings read model (iteration 4) |
| Saga replies | System services | lms-library-process |

The monolith replaces its in-process `LendingEvent` source with a RabbitMQ consumer for lending events. Its listener already runs after commit and asynchronously (`…/notificationmanagement/services/LendingEventListener.java:30-31`), so the notification logic is unchanged.

### 4.4 Evaluation

| Driver | Status | Reason |
|---|---|---|
| QS-AVAIL-03 | Addressed by design | While a participant is down, its commands wait in its queue and the saga stays pending; after recovery the steps complete. The outbox and idempotent consumers prevent lost and duplicated effects. Verified by #46: met (§7). |
| #41, #42, #43 | Addressed by design | Each story has an orchestrator, ordered steps and compensations. |
| QS-COMPAT-01 | Addressed by design | Message contracts are verified with Pact message pacts (`docs/P2-ORCHESTRATION.md` §2, CDC). |
| New risk | The broker becomes a shared dependency | §10, R1. |

## 5. Iteration 4: Read-Heavy Queries

**Goal.** Serve the reporting queries that joined several contexts in the monolith (B8) after the data is split, without load on the transactional stores.

**Element decomposed.** lms-lendings (read side).

**Drivers.** QS-PERF-02, ASR-PERF.

### 5.1 Design Concepts Considered

| Concept | Outcome | Reason |
|---|---|---|
| API composition (query several services and join in memory) | Rejected | Each report then depends on the availability of every service and performs several remote calls per request. |
| Read replicas of the relational store | Rejected | They scale reads but do not solve the absence of book and genre data in the lendings database. |
| CQRS with a denormalized read model built from events | Selected (ADR 0008) | Reports are precomputed from `lendings.*`, `books.*` and `readers.*` events and do not touch the write side. |
| Read model in PostgreSQL | Rejected | A document per report row fits the denormalized report shape without joins; a separate engine also isolates analytical load from the transactional engine. |
| Read model in MongoDB (polyglot persistence) | Selected | Document store matched to the report shape. |

### 5.2 Instantiated Elements

lms-lendings contains a projection component that consumes events and writes documents to MongoDB, and query endpoints that read only from MongoDB. Three reports are built (#40). The read model is eventually consistent; its staleness (time from the commit of the source event to the visibility in the report) is measured by #40.

### 5.3 Evaluation

| Driver | Status | Reason |
|---|---|---|
| QS-PERF-02 | Addressed by design | Writes go to PostgreSQL; reports read MongoDB. Analytical load no longer competes with the write path (B8). |
| New risk | Stale reports; one more datastore to operate | §10, R4 and R5. |

## 6. Iteration 5: Deployment

**Goal.** Allocate the deployables to the runtime so that instance loss, updates and peaks are handled.

**Element decomposed.** The runtime environment (Docker Swarm on the stand-in host).

**Drivers.** QS-AVAIL-01, QS-AVAIL-02, QS-PERF-01, QS-ELAST-01, QS-ELAST-02.

### 6.1 Design Concepts Considered

| Concept | Outcome | Reason |
|---|---|---|
| Redundancy: at least 2 instances per stateless service | Selected | QS-AVAIL-01 and QS-AVAIL-02 require a surviving instance; quality-scenarios §4 sets the floor of two instances. |
| Swarm rolling update with health checks and automatic rollback | Selected | QS-AVAIL-02; parameters in `docs/P2-ORCHESTRATION.md` §2 (Rollback). |
| Script-driven scaling | Selected | Swarm has no autoscaler; thresholds of QS-ELAST-01 and QS-ELAST-02. |
| Separate stack for the microservices | Selected | Stack `lms-arq` (`infra/stack/arqsoft.yml`), apart from the baseline stack `lms-mono` (`infra/stack/monolith.yml`) and from the ODSOFT stack, so that experiments do not interfere. |
| Gateway load balancing over Swarm service names | Selected | The gateway resolves each service by its Swarm name; Swarm balances over the instances. |
| Replicated databases and broker | Rejected for this project | One host gives no hardware redundancy; a cluster on one host adds resource use without removing the host as a single point of failure (§10, R1, R6). |

### 6.2 Allocation

| Element | Instances | Stateful |
|---|---|---|
| lms-gateway | 2 | No |
| lms-library-process | 2 | No (saga state in its database) |
| lms-books, lms-authnusers, lms-readers, lms-lendings | 2 (minimum), scaled by script | No |
| monolith (notifications) | 1 | No; see §10, R7 |
| PostgreSQL per service | 1 each | Yes |
| MongoDB (lms-lendings read model) | 1 | Yes |
| RabbitMQ | 1 | Yes |

The outbox poller runs in every instance. Instances claim outbox rows with a row lock (`SELECT … FOR UPDATE SKIP LOCKED`), so that two instances do not publish the same row concurrently; a remaining duplicate is absorbed by the idempotent consumers. The lending number of B5 is generated from a database sequence in lms-lendings instead of a count, because two instances would otherwise collide more often than the single monolith instance.

### 6.3 Evaluation

| Driver | Status | Reason |
|---|---|---|
| QS-AVAIL-01, QS-AVAIL-02 | Addressed by design | Two instances, health checks, rolling update with rollback. Verified by #46 for QS-AVAIL-01 (met, §7); QS-AVAIL-02 has no experiment. |
| QS-PERF-01 | Addressed by design | lms-books scales independently; the search path no longer shares resources with lendings. To be verified by #45 against 1.25 × the baseline at the knee; result in §7 (partly met). |
| QS-ELAST-01, QS-ELAST-02 | Addressed by design | Scaling script with the thresholds of the scenarios. Verified by #46: the rules are met (§7). |
| Conflict with parsimonious hardware | Accepted | The microservice stack runs more containers than the baseline; the overhead is measured and reported in #45 (quality-scenarios §4). |

## 7. Iteration 6: Evaluation and Revision with Measured Results

**Goal.** Compare the measured results with the response measures and revise decisions where a driver is not met.

**Inputs.** #45 (monolith ×1, monolith ×2 and `lms-arq` ×2 under the peak profile), #46 (instance kill of lms-lendings, stop of lms-books, elasticity with the scaling script), #40 (read model staleness), and the value of Y from assessment §6.

Y is measured: **Y = 400 iterations per second**, the median knee of `mono-x1-knee` (`performance/results/arq-compare-mono-x1-knee/2026-12-30-6a3b13c/summary.md`; performance.md §5.2; assessment §6). The verdicts below apply the revision rules at the end of this section. These rules were written before the measurement.

| Scenario | Response measure | Measured | Evidence | Met | Revision |
|---|---|---|---|---|---|
| QS-PERF-01 (knee) | Throughput at the p95 limit ≥ 1.25 × baseline (≥ 500 it/s) | Knee of `arq-x2` 500 it/s in 3 of 3 runs, against 400 it/s for `mono-x1` and `mono-x2` | `performance/results/arq-compare-arq-x2-knee/2026-12-30-f4a5030/summary.md`, `performance/results/arq-compare-mono-x1-knee/2026-12-30-6a3b13c/summary.md`; performance.md §5.2 | Yes, exactly at the limit (step resolution 100 it/s) | None |
| QS-PERF-01 (hold) | p95 ≤ 500 ms and errors ≤ 1% at 1.5 × Y | p95 6,948 ms, errors 7.17% (row `all`). `login`: p95 18.2 s, 53% errors. Other paths within the limits: book reads p95 70 ms, `create_lending` p95 316 ms and 0.83% errors | `performance/results/arq-compare-arq-x2/2026-12-30-d4e4fb2/summary.md`; performance.md §5.3 | Not met | D6.1, D6.2 |
| QS-PERF-01 (overall) | Both measures above | Knee met, hold not met | As above | Partly | D6.1, D6.2 |
| QS-PERF-02 | Read p95 with writes ≤ 1.25 × without | `book_by_isbn` 69.9 ms against 9.0 ms; `books_by_title` 70.0 ms against 9.2 ms (about 7.7 ×) | `performance/results/arq-compare-arq-x2/2026-12-30-d4e4fb2/summary.md`, `performance/results/arq-compare-arq-x2-reads/2026-12-31-7bef742/summary.md`; performance.md §5.3, §5.4 | Not met | D6.1, D6.3 |
| Overhead (quality-scenarios §4) | Reported, no limit | `arq-x2`: about 540% CPU and 6.9 GiB in 21 containers; `mono-x2`: about 550% CPU and 1.4 GiB in 3 containers | performance.md §5.4 (row Overhead), `stats.csv` of each run | Reported; memory about 5 × | D6.4 |
| Gateway hop (R8) | Rule 2: examined when the host is not saturated | About +1 ms at p50; p95 unchanged | performance.md §5.4 (row Gateway hop) | Not a cause | None |
| QS-AVAIL-01 | Errors ≤ 1%; no gap > 5 s; healthy count ≤ 60 s | Kill of one lms-lendings instance under 0.5 × Y, 3 runs: errors ≤ 0.012%, longest interval without success ≤ 0.078 s, back to 2 of 2 healthy in 16–17 s. Monolith reference (#34, database stop): 93–95% errors in every group during the outage, errors end 15 s after the database restart | `performance/results/arq-avail-kill-lendings/2026-12-31-1b3651e/run-{1,2,3}/summary.md`; availability-elasticity.md §2, §5.1; `performance/results/arq-baseline-db-stop/2026-12-31-6a3b13c/x1/summary.md`; assessment.md §3.2 | Met | None |
| QS-AVAIL-02 | As QS-AVAIL-01 during a rolling update | Iteration 7 (§11): rolling update of lms-lendings under 0.5 × Y, 3 runs: errors 0.00–0.01 %, none in the update phase; longest interval without success 0.046–0.060 s; update completed after 54 s | `performance/results/arq-rolling-update-improved/2026-12-31-109e675/run-{1,2,3}/summary.md` | Met (iteration 7) | D6.6, D7.1 |
| QS-AVAIL-03 | Unrelated endpoints ≤ 1% errors; pending effects complete after recovery | lms-books stopped for 60 s under 0.5 × Y, 3 runs: lending paths ≤ 0.01% errors, longest interval without success ≤ 0.24 s; a lending is accepted (`201`) during the outage; the copy becomes `LENT` 12–14 s after the restart and available 1 s after the return; lent-copy count 0 → 1 → 0. The book paths fail while their owner is down (95–97% in the outage), about 11% of all requests; this degradation is expected and not judged. Earlier evidence of #39: convergence 15–18 s; ordering fixes checked with 2 × 200 create-and-return pairs | `performance/results/arq-avail-stop-books/2026-12-31-3decdbf/run-{1,2,3}/summary.md` and `convergence/convergence.log`; availability-elasticity.md §3; messaging.md §7.1, §8; `docs/arqsoft/raw/39-messaging/2026-12-30-48d2ee5-ordering/` | Met (no lost or duplicated effect) | Rule 3 applied in #39 only: the consumers of lms-books and of the copy replica were revised, not the interaction style. No further revision |
| QS-ELAST-01 | Scale-up after 1 min with p95 > 500 ms | Scaled service lms-authnusers (`LOGIN_SHARE=0.25`), 3 runs: 2 → 3 and 3 → 4 after 64–70 s above the limit. Login errors stay at about 50% (49.6–51.8%) during the peak hold; other paths at most 1 error in about 160,000 requests | `performance/results/arq-elasticity/2026-12-31-f43cc68/run-{1,2,3}/` (`scale.log`, `replicas.csv`, `summary.md`); availability-elasticity.md §4.2, §4.3 | Rule met; no capacity gain on one host | D6.7, D6.8 |
| QS-ELAST-02 | Scale-down after 3 min below 0.5 × Y; resource release | 4 → 3 and 3 → 2 after 181–187 s below 200 req/s; minimum 2 instances; stack memory −520 to −650 MiB, lms-authnusers memory −500 to −600 MiB | `performance/results/arq-elasticity/2026-12-31-f43cc68/run-{1,2,3}/` (`scale.log`, `replicas.csv`, `stats.csv`); availability-elasticity.md §4.2, §5.2 | Met | D6.4 (the fixed infrastructure limits the release) |
| Read model staleness (#40) | ≤ 5 s (rule 4) | End to end, 30 rounds per run: p50 470/444/471 ms, p95 492/1,315/494 ms; the 1.3 s tail comes from a run on a shared host | `performance/results/arq-cqrs-staleness/2026-12-30T0503Z-81c4c93/`, `…/2026-12-30T0612Z-68a3d16/`, `…/2026-12-30T0639Z-7f75b3c/`; cqrs-read-model.md §7 | Within the bound | D6.5 |
| Sagas #41–#43 | Rejection, happy path and compensation | Demonstrated for the three sagas | `docs/arqsoft/raw/stories/{41,42,43}/2026-12-30-7f75b3c/`; saga documents §5.1 | Yes | None |
| QS-COMPAT-01..03 | CI gate, additive changes, `/api/v2` | QS-COMPAT-01 and QS-COMPAT-02: contract break and additive demonstrations of #44 (`contracts.md` §4, §6); QS-COMPAT-03: no `/api/v2` path exists | `contracts.md` §4, §6 | 01, 02: yes (build gate, not the image publication); 03: not demonstrated. Iteration 7 (§11): 01 enforced by the Jenkins job `arqsoft-ci`, demonstrated pass and block (`docs/arqsoft/raw/44-contracts/2027-01-01-b9784b2-u7-pass/`, `…/2027-01-01-138b9f2-u7-block/`) | `traceability.md` §4; D7.4 |
| C-API-LED | Layers identifiable | Satisfied by design (§2.4) | §2.4 | Yes | None |

Revision rules decided before the measurement, so that the results do not bias the choice:

- If QS-PERF-01 is not met and the CPU of the host is saturated, the result is attributed to the single host (quality-scenarios §4) and reported; the decomposition is kept, and the instance count of lms-books is the parameter to revise.
- If QS-PERF-01 is not met and the host is not saturated, the gateway hop and the lms-books search query (B1, B2 in the supplied code) are examined first.
- If QS-AVAIL-03 shows lost or duplicated effects, the outbox and idempotency implementation is revised, not the interaction style.
- If the read model staleness of #40 exceeds the 5 s bound of the process API, the reports are documented as eventually consistent with the measured bound.

### 7.1 Application of the Revision Rules

- **Rule 1 (QS-PERF-01 not met, host saturated).** At 1.5 × Y the host is CPU-bound: lms-authnusers alone has a mean of 132% and a peak of 686% CPU per container (performance.md §4, `arq-compare-arq-x2`). The shortfall is therefore attributed to the single host (quality-scenarios §4) together with the cost of login. The rule names the instance count of lms-books as the parameter to revise. The measurement shows that this parameter is the wrong one: the book reads stay at p95 70 ms, and only `login` fails. The rule is therefore applied with the measured bottleneck in place of lms-books (D6.1).
- **Rule 2 (host not saturated).** It does not apply. The gateway hop was still examined: it adds about 1 ms at p50 and does not change p95. B1 and B2 are not the cause, because the search paths meet the latency limit.
- **Rule 3 (lost or duplicated effects).** #39 found reordered lending events that left copies `LENT`. The fix changed the consumers (`last_lending_number` in lms-books and the version check of the copy replica), not the interaction style. The check of QS-AVAIL-03 under load in #46 (`arq-avail-stop-books`) shows no lost or duplicated effect, so no further revision is made.
- **Rule 4 (staleness > 5 s).** It does not apply. The reports are documented as eventually consistent, with a measured p95 below 0.5 s on an isolated host.

### 7.2 Revision Decisions

| ID | Decision | Reason | Status |
|---|---|---|---|
| D6.1 | The decomposition is kept. The parameter to revise for QS-PERF-01 is the capacity of lms-authnusers: more instances, or a lower cost factor of the password hash, or both. | The knee improves by 25%, and every path except `login` meets the limits at 1.5 × Y. The bottleneck is in one supplied service, not in a boundary. | Decided; not implemented or measured in this project |
| D6.2 | The service boundaries of the login path are not changed. Token reuse by clients is the cheaper alternative to more hashing capacity. | The k6 workload logs in on 15–18% of the iterations. A client that reuses its token removes most of this cost. | Recorded as an option |
| D6.3 | QS-PERF-02 is recorded as not met. Its cause is CPU contention on the single host, not database contention. The data ownership of iteration 2 is kept. | The reads do not wait on a shared pool or schema (performance.md §5.4, row Data ownership). Separate hosts, or limits on CPU per service, would remove the contention; both are outside the single-host constraint. | Accepted (R5, R6, R10) |
| D6.4 | The memory overhead (about 5 × the baseline) is accepted and reported against parsimonious hardware. No service is merged to reduce it. | Merging services (alternative C, §8) reduces containers but restores the failure coupling of assessment §3.1. Lower JVM heap limits per container are the next step. | Accepted (R5) |
| D6.5 | The lending reports are documented as eventually consistent, with a measured p50 of about 0.47 s and p95 below 0.5 s. The outbox poll delay of 500 ms is the dominant term. | Rule 4. | Closed (R4) |
| D6.6 | QS-AVAIL-02 stays addressed by design only. | No rolling-update experiment exists (traceability.md G1). | Superseded by D7.1 (measured, met) |
| D6.7 | QS-AVAIL-01, QS-AVAIL-03 and the scaling rules of QS-ELAST-01 and QS-ELAST-02 are met; no revision of the decomposition, the instance count or the interaction style follows. Scaling targets lms-authnusers, not lms-books, because #45 locates the bottleneck there (D6.1). | #46 results (§7 table). | Closed |
| D6.8 | On one host, scaling lms-authnusers adds no login capacity: under CPU saturation its health check (3 s timeout, 3 retries) fails, Swarm restarts instances, and new instances compete for the same CPUs during their start. The next steps are a longer health check timeout and the measures of D6.1 (cheaper hash, token reuse); more hosts are outside the constraint. | availability-elasticity.md §4.3, `replicas.csv` | Decided; not implemented (R10, R11) |

## 8. Comparison of Decomposition Alternatives

| Criterion | A. One service per module (8) | B. One service per bounded context (chosen) | C. One circulation service |
|---|---|---|---|
| Services | books, authors, genres, users, readers, lendings, notifications, auth | lms-books, lms-authnusers, lms-readers, lms-lendings (+ monolith for notifications) | lms-books, lms-authnusers, one service for readers and lendings |
| Cohesion | Low: `author ↔ book` and `book ↔ genre` cycles (assessment §4.1) become remote calls or events inside one context | High: cycles stay inside a service; only `book ↔ lending` and `lending ↔ reader` cross a boundary | High inside circulation |
| Reuse of supplied services | Requires splitting lms-books into three | Reuses lms-books and lms-authnusers unchanged in scope | Reuses both |
| Failure isolation (QS-AVAIL-03) | Highest count of isolated units, but most stories need several of them available | A lending failure does not affect reader registration and vice versa | A fault in lendings also stops reader management |
| Independent scaling (QS-PERF-02, QS-ELAST-*) | Fine-grained | Lendings (write-heavy) and readers scale separately | Readers and lendings scale together |
| Sagas for #41–#43 | More participants per saga (genre and book in different services for #41) | 2–3 participants per saga | #42 and #43 partly local, fewer sagas |
| Resource use on one host | Highest: 8 services × 2 instances + 8 databases | Medium | Lowest |
| Risk of the migration | Highest | Medium | Lowest |

Alternative C is attractive because #42 and #43 then touch fewer services. It is rejected because readers and lendings have different load profiles (lendings are on the write hot path, readers are not) and different reasons to change, and because a single circulation service repeats on a smaller scale the failure coupling of assessment §3.1. Alternative A is rejected because it splits the catalogue, whose internal cycles show that it is one context, and because it multiplies the infrastructure on a single host, which conflicts with the parsimonious use of hardware (quality-scenarios §4).

## 9. Migration Scope (Strangler Fig)

| Capability | Phase | Reason |
|---|---|---|
| Books, authors, genres | Already served by lms-books | Supplied; the gateway routes these paths away from the monolith first. |
| Accounts, authentication | Already served by lms-authnusers | Supplied. |
| Readers | Moved first, to lms-readers | Needed by #42, #43 and #41 (genre interests). Its coupling to the user hierarchy (`Reader extends User`) is removed by the `userId` reference (iteration 2). |
| Lendings, fines, policies | Moved first, to lms-lendings | On the write hot path (QS-PERF-02) and the source of the concurrency defect B5; needed by #42 and #43. |
| Notifications | Stays in the monolith | Depends only on lending events (assessment §4.1), so it is reachable by an event consumer without code changes to its logic. None of #41–#43 needs it. Moving it adds a service without improving any driver. |
| Reporting | Rebuilt as the read model of lms-lendings | The monolith queries (B8) cannot run after the data split. |

After the migration, the gateway routes no client path to the monolith except those of notifications. The monolith reads no other service's data; it only consumes lending events. The next migration step, outside this project, is a notification service that consumes the same events, after which the monolith is removed.

## 10. Residual Risks and Unmet Drivers

| ID | Risk | Affected driver | Mitigation | Status |
|---|---|---|---|---|
| R1 | RabbitMQ is a single instance and a shared dependency of every saga and replica | QS-AVAIL-03 (its assumption: the broker stays available) | Outbox keeps events while the broker is down; publishers resume afterwards. No broker cluster on one host. | Accepted |
| R2 | Replicas in lms-lendings lag behind their owners | Correctness of #43, lending creation | The owner validates the command (`MarkCopyLost`, `SuspendLending`); conflicts are rejected by the owner and compensated | Accepted, bounded by event latency |
| R3 | A saga can stay pending while a participant is down; the client receives 202 | QS-AVAIL-03, usability | Operation resource `/api/v1/operations/{id}`; steps resume after recovery | Accepted |
| R4 | Read model staleness | QS-PERF-02 reports | Measured by #40: p50 about 0.47 s, p95 below 0.5 s on an isolated host; reports documented as eventually consistent (D6.5) | Accepted, measured |
| R5 | More containers and datastores than the baseline on one host | Parsimonious hardware, QS-PERF-01 | Measured by #45: similar CPU at the same load, about 5 × the memory (6.9 GiB against 1.4 GiB). Lower heap limits per container are the next step (D6.4); scale-down to two instances | Accepted, unmet for memory |
| R6 | One host for every element | QS-AVAIL-*, QS-PERF-02 | Out of scope (ADR 0001, ADR 0002); scenarios cover instance failure only. #45 shows that CPU contention on this host is the cause of the QS-PERF-02 shortfall (D6.3) | Accepted, unmet for host failure and for read isolation under peak load |
| R7 | Notifications run in one monolith instance; the overdue scheduler is not safe for two instances (assessment §3.1) | QS-AVAIL-01 for notifications | Messages wait in the queue while the instance restarts | Accepted for the legacy part |
| R8 | The gateway adds one hop to every request | QS-PERF-01 | Measured by #45: about +1 ms at p50, no change at p95 | Closed |
| R9 | Y depends on a correctness defect: the monolith knee is set by 409 errors on concurrent lendings (B5), close to the 1% limit | Every Y-relative scenario | Y = 400 it/s is measured (3 of 3 runs). An earlier, discarded campaign gave 300. The dependency is stated in performance.md §5.2 and quality-scenarios §1.2 | Accepted, measured |
| R10 | lms-authnusers saturates under peak login load (p95 18.2 s, 53% errors at 1.5 × Y); scaling to 4 instances keeps about 50% login errors (#46) | QS-PERF-01 (hold), QS-ELAST-01 (effect) | Longer health check and CPU reservation (D7.2: login errors 0.46 % at 1.5 × Y, login p95 20.8 s); verified-password cache (D7.5, ADR 0011: login p95 6.0 ms, 0.00 % errors at 1.5 × Y); lower the hash cost (D6.1); token reuse by clients (D6.2) | Closed for the protocol workload; open for logins of unique users |
| R11 | Elastic scale-up and the health checks interact badly on one CPU-saturated host: saturated instances fail their health check and are restarted; the rolling update has no experiment | QS-ELAST-01 (effect), QS-AVAIL-02 | Measured by #46: scaling rules met, availability scenarios QS-AVAIL-01 and QS-AVAIL-03 met. Longer health check timeout (D6.8, D7.2): restarts removed, no capacity gain (iteration 7). Rolling update measured and met (D7.1) | Accepted for scaling; closed for QS-AVAIL-02 |

## 11. Iteration 7: Measured Improvements

**Goal.** Close the gaps of iteration 6 that have a cause inside the design, and measure each change under the conditions of iteration 6.

**Inputs.** The unmet items of §7 (QS-PERF-01 hold, QS-PERF-02, the effect of QS-ELAST-01), gaps G1, G2 and G5 of `traceability.md`, the fixes on the branch `improve/p2` (`docs/arqsoft/improvements/`), and their independent verification (`docs/arqsoft/improvements/verification.md`).

| Item | Change | Measured result | Met |
|---|---|---|---|
| QS-AVAIL-02 (G1) | New experiment `performance/resilience/arq-rolling/rolling-update.sh`: rolling update of lms-lendings under 0.5 × Y with the `update_config` of iteration 5 | errors 0.00–0.01 %, longest interval without success 0.046–0.060 s, update completed after 54 s (3 runs) | Yes |
| QS-COMPAT-01 (G2) | Jenkins job `arqsoft-ci` (`infra/ci/arqsoft/Jenkinsfile`): `verify` of the four new services, contract tests, broker verification and `can-i-deploy` | green on `improve/p2`; a breaking change of `CopyCreated` passes `verify` and fails in `Contract gate` with `Computer says no` | Yes |
| G5 | ADR 0010 records the elasticity, rolling-update and CPU-allocation decisions with alternatives and revisit conditions | — | Yes |
| QS-PERF-01 hold | Cycle 1: health check of lms-authnusers tolerant of saturation (15 s timeout, 6 retries, 180 s start period) and a CPU reservation of 1.0 per instance. Cycle 2: verified-password cache in lms-authnusers (ADR 0011) | cycle 1: errors 7.17 % → 0.15 %, p95 6,948 ms → 12,435 ms; cycle 2 (`99223ea`): p95 12.1 ms (12.1–12.3), errors 0.02 %; login p95 6.0 ms, 0.00 % | Yes (cycle 2) |
| QS-PERF-02 | Bounded response cache of book reads in lms-books, invalidated by catalogue writes and book events | ratio 7.7 × → 2.6 × (cycle 1) → 1.9–2.1 × (cycle 2; target 1.25 ×); book-read p95 with writes 70 ms → 15 ms → 3.5–3.8 ms | No |
| QS-ELAST-01 effect | Same changes as QS-PERF-01 | cycle 1: restarts removed, no capacity gain after the scale-up; cycle 2: 2 instances serve the peak with 0 errors and a login p95 of about 5 ms, so the scale-up rule is not triggered and the effect of scaling is not observable | No (as formulated) |

| ID | Decision | Reason | Status |
|---|---|---|---|
| D7.1 | The rolling-update policy of iteration 5 (`parallelism: 1`, `order: start-first`, `failure_action: rollback`) is kept. | QS-AVAIL-02 is met with a margin of two orders of magnitude on both measures. | Closed |
| D7.2 | The health check of lms-authnusers tolerates up to about 90 s of slow answers, and each instance reserves one CPU. The BCrypt cost stays at 10. | The change removes the replacement loop of D6.8 and almost all login errors without a security trade-off. It cannot add CPU to the host. | Closed; latency target unmet (R10) |
| D7.3 | The book-read cache of lms-books is kept, with a TTL of 60 s as the bound of staleness across instances. | It lowers the book-read p95 under writes by a factor of 4.6 and the `books-db` CPU; the ratio of QS-PERF-02 remains limited by the CPU of the host. | Closed; ratio unmet (R6) |
| D7.4 | The contract gate of the new services runs in one pipeline, `arqsoft-ci`, separate from the ODSOFT pipelines. | The contracts are cross-service, so one build at one commit verifies all of them (`U7-ci-contract-gate.md`). | Closed |
| D7.5 | lms-authnusers verifies a repeated correct password against an HMAC-SHA256 digest held in memory for up to 10 minutes, keyed on the stored BCrypt hash; a wrong password always costs one BCrypt computation, and stored hashes keep cost 10 (ADR 0011). | After D7.2, the cause of the QS-PERF-01 shortfall was the CPU cost of one BCrypt computation per login (about 5 cores at 80 logins per second). The cache removes it for repeated logins and meets QS-PERF-01 at the hold (`verification.md` §13.3). The gain depends on repeated logins of the same users. | Closed; R10 closed for the protocol workload |

After cycle 2, QS-PERF-01 is met at the hold. The remaining shortfall of QS-PERF-02 (1.9–2.1 ×, about 2 ms at the p95) has one measured cause, the shared CPU of the single host (revision rule 1); the revisit conditions are in ADR 0010. QS-ELAST-01 cannot show a capacity gain, because the workload of the protocol no longer triggers the scale-up rule (`verification.md` §13.5). The revisit conditions of the password cache are in ADR 0011.
