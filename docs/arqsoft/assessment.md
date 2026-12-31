# Assessment of the Current Architecture

This document assesses the Project 1 monolith (`monolith/`), which is the baseline of the ARQSOFT Project 2 re-engineering (rubric criteria 1.1 and 2.4). It identifies the baseline version, the hot paths and suspected bottlenecks, the propagation of failures and the limits on independent deployment. It also defines the two baseline measurements, the failure experiment and the capacity knee Y, and records their results.

Code references point to `monolith/src/main/java/pt/psoft/g1/psoftg1/` (abbreviated `…/`) at the baseline commit unless stated otherwise. Scenario identifiers refer to `docs/arqsoft/quality-scenarios.md`.

## 1. Baseline Identification

| Item | Value |
|---|---|
| Git tag | `p2-arqsoft-baseline` |
| Commit | `6a3b13cac1a8ff7ed6790b3026605567c803a8f1` |
| Image | `lms-monolith:6a3b13c`, built by `performance/load/arq-baseline/stack.sh` from `git archive p2-arqsoft-baseline:monolith` |
| Image ID | recorded in `stack.txt` of each result directory (§6, §7) |
| Runtime | Swarm stack `lms-mono` (`infra/stack/monolith.yml`): service `app` (1 or 2 replicas), service `db` (one PostgreSQL 16 instance) |
| Host | Stand-in host (ADR 0002), shared with k6 |

The tagged commit differs from the Project 1 code in deployment artefacts only. It adds the PostgreSQL JDBC driver as a runtime dependency (`monolith/pom.xml`) and a multi-stage `monolith/Dockerfile` that follows the pattern of `services/lms-books/Dockerfile`. No class under `monolith/src` changes. PostgreSQL replaces the H2 server of Project 1 (`monolith/src/main/resources/application.properties:32`) so that the baseline and the microservices use the same database engine, which is a precondition for the comparison of #45.

The stack sets two properties for comparability. `BIBLIOGRAPHIC_ENRICHMENT_ENABLED=false` removes the calls to external bibliographic APIs from `GET /api/books/{isbn}` (§2.2), because the supplied lms-books service has no such calls and external latency is not under the control of the experiment. The stack first starts one replica and scales afterwards, because the bootstrap data loader (`…/bootstrapping/Bootstrapper.java`, profile `bootstrap`) is not safe for concurrent execution.

## 2. Hot Paths and Suspected Bottlenecks

### 2.1 Request Flow of the Hot Paths

```mermaid
flowchart LR
  C[Client] -->|JWT| F[Spring Security filter chain]
  F --> BC[BookController]
  F --> LC[LendingController]
  BC --> BS[BookService] --> BR[(book, book_authors, author, genre)]
  LC --> LS[LendingServiceImpl]
  LS --> BR
  LS --> RR[(reader_details, t_user)]
  LS --> LR[(lending)]
  LS -. after commit, async .-> N[LendingEventListener → notifications]
  subgraph DB[One PostgreSQL schema]
    BR
    RR
    LR
  end
```

All three hot paths of QS-PERF-01 and QS-PERF-02 run in one JVM and use one connection pool to one schema. A slow query on any table therefore consumes threads and connections that every other path needs.

### 2.2 Findings

| # | Finding | Evidence | Effect on the hot paths |
|---|---|---|---|
| B1 | Title search uses a leading-wildcard `LIKE` | `…/bookmanagement/infrastructure/repositories/impl/SpringDataBookRepository.java:38` (`LIKE %:title%`) | No B-tree index applies; each request scans the `book` table. Cost grows with catalogue size. |
| B2 | Title search loads authors per book | `…/bookmanagement/api/BookViewMapper.java:22,36` maps `book.getAuthors()`; `…/bookmanagement/model/Book.java:45` is a lazy `@ManyToMany` | One additional query per book in the result (N+1). The response time of `GET /api/books?title=` grows with the number of matches. |
| B3 | Results of the three search criteria are merged in memory | `…/bookmanagement/api/BookController.java:212-240` | Three independent queries and a `HashSet` merge, without paging. Large result sets are fully materialised. |
| B4 | Eager joins on every lending read | `…/lendingmanagement/model/Lending.java:68,74` (`FetchType.EAGER` on `Book` and `ReaderDetails`) | Every query that returns lendings also joins book and reader data, including list and count-based reports. |
| B5 | Lending number from a count | `…/lendingmanagement/services/LendingServiceImpl.java:90` (`getCountFromCurrentYear() + 1`), query at `…/lendingmanagement/infrastructure/repositories/impl/SpringDataLendingRepository.java:31`, unique constraint at `Lending.java:41` | `POST /api/lendings` performs a full count of the year's lendings per request. Two concurrent creations read the same count and one fails on the unique constraint. The probability grows with load and with the number of replicas. |
| B6 | Reader number from a count, without uniqueness | `…/readermanagement/services/ReaderServiceImpl.java:70`, query at `…/readermanagement/infrastructure/repositories/impl/SpringDataReaderRepositoryImpl.java:44-49` | Registration can assign an existing reader number. A later lookup by reader number returns two rows and fails (`IncorrectResultSizeDataAccessException`). This was observed in a functional check of the image: the first eight registered readers received the numbers of the bootstrap readers, because the bootstrap loader moves their creation date to 2024 (`…/bootstrapping/UserBootstrapper.java:60`). |
| B7 | Lending creation reads three modules in one transaction | `LendingServiceImpl.java:66-96` | Book lookup, reader lookup, active-lending context and policy evaluation run in one database transaction. This is the widest transaction of the hot paths. |
| B8 | Reporting queries share the transactional schema | `SpringDataBookRepository.java:23-30` (top 5 books, `JOIN Lending`), `SpringDataReaderRepositoryImpl.java:51-57` (top readers), `:60-68` (top readers by genre, four-table join) | Analytical joins over `lending`, `book`, `genre` and `reader_details` compete with the hot paths for the same connection pool and buffers. They are not on the hot paths but degrade them when they run. |
| B9 | Server errors are reported as HTTP 403 | `…/configuration/SecurityConfig.java:226-227` (`/**` requires `ADMIN`, which also covers the `/error` dispatch) | A 5xx raised in a controller reaches the client as 403 with an empty body. Clients and load tests cannot distinguish it from an authorisation denial by status code alone. The k6 scripts of §6 and §7 classify a 403 with an empty body as a server error. |

B1 to B3 make `GET /api/books?title=` the read path most sensitive to data volume. B5 and B7 make `POST /api/lendings` the path most sensitive to concurrency. `GET /api/books/{isbn}` is a lookup by a unique key (`SpringDataBookRepository.java:19`) and is expected to saturate last.

## 3. Failure Propagation

### 3.1 Analysis

| Shared element | Evidence | Consequence of its failure |
|---|---|---|
| One database | `infra/stack/monolith.yml`, service `db`; one datasource in `application.properties` | Every capability that reads or writes data fails, including authentication: `POST /api/public/login` loads the user from `t_user`. |
| One process | One Spring Boot application | A memory leak, thread exhaustion or a crash stops all capabilities of that instance. With two replicas the other instance continues, but both share B5 and the database. |
| One connection pool | Default HikariCP pool of the application | Slow reporting queries (B8) or a database stall hold connections. Fast paths then wait up to the pool connection timeout and fail together. |
| Local file storage | `…/shared/services/FileStorageService.java:57`, `file.upload-dir` in `application.properties:77` | With two replicas a photo stored by one instance is not visible to the other. This is a consistency failure rather than an outage. |
| Scheduled job in every instance | `…/lendingmanagement/services/OverdueNotificationScheduler.java:41` | With two replicas the overdue check runs twice and can notify readers twice. |

The only isolation in the monolith is the asynchronous notification listener (`…/notificationmanagement/services/LendingEventListener.java:30-31`, `@Async` after commit): a failing notification channel does not fail the lending. No other capability is isolated from the failure of another.

### 3.2 Experiment: Database Stop

The experiment supports the claim that the database is a single point of failure for every capability.

| Item | Value |
|---|---|
| Script | `performance/resilience/arq-baseline-db-stop/db-stop.sh`, k6 script `db-stop.js`, summary `db_stop_summary.py` |
| Load | Constant arrival rate of 0.5 × Y (normal load, quality-scenarios §1.3; Y = 400 iterations per second, §6.2) for 240 s, requests spread uniformly over six endpoint groups |
| Groups | `books` (`GET /api/books/{isbn}`), `books_search` (`GET /api/books?title=`), `authors` (`GET /api/authors?name=`), `readers` (`GET /api/readers?name=`), `lendings` (`GET /api/lendings/{year}/{seq}`), `auth` (`POST /api/public/login`) |
| Stimulus | At t = 60 s `docker service scale lms-mono_db=0`; at t = 120 s `docker service scale lms-mono_db=1` |
| Error | k6 status 0 (timeout or connection error) or HTTP status ≥ 400. All requests of the experiment are valid and expected to succeed. |
| Output | `performance/results/arq-baseline-db-stop/<date>-<sha>/x<replicas>/`: `events.log` (timestamps of the stimulus), `summary.md` (error rate per group and phase), `summary.json`, `raw.json.gz`, `stats.csv`, `app.log`, `stack.txt`, `command.txt` |

Expected result: the error rate of every group is close to 0% before the stop, close to 100% during the stop and returns to close to 0% after the database is healthy. Requests are attributed to a phase by their completion time, so requests that wait for a connection during the outage can be counted in the recovery phase.

Result (2026-12-31, one replica, 200 requests per second, raw results in `performance/results/arq-baseline-db-stop/2026-12-31-6a3b13c/x1/summary.md`):

| Group | Before | Outage | Recovery |
|---|---|---|---|
| `books` | 0.0% | 93.5% | 12.9% |
| `books_search` | 0.0% | 94.0% | 12.0% |
| `authors` | 0.0% | 93.7% | 12.4% |
| `readers` | 0.0% | 92.9% | 11.8% |
| `lendings` | 0.0% | 94.7% | 12.6% |
| `auth` | 0.0% | 93.8% | 12.6% |

The result matches the expectation. Every group, including authentication, fails during the outage, with no group protected by another resource. The first error occurs 3 s after the stop, and the last error 15 s after the start of the database; the recovery errors are the requests of these 15 s. The database is therefore a single point of failure for every capability. `docs/arqsoft/availability-elasticity.md` §5.1 compares this result with the faults of `lms-arq`.

## 4. Deployment Coupling

| Limit | Evidence | Consequence |
|---|---|---|
| One deployable | One Maven module (`monolith/pom.xml`), one image | Any change to any module requires a rebuild, a full test run and a redeployment of all capabilities. |
| One schema | One datasource; `spring.jpa.hibernate.ddl-auto=update` | A schema change for one module is applied by the whole application. No module owns its tables. |
| `Reader` extends `User` | `…/usermanagement/model/Reader.java:6` | Readers and users share one entity hierarchy and table (`t_user`). Reader management cannot be deployed without user management. |
| `Lending` → `Book`, `ReaderDetails` | `…/lendingmanagement/model/Lending.java:68-75` | Lendings hold object references and foreign keys to the catalogue and to readers. |
| `ReaderDetails` → `Genre` | `…/readermanagement/model/ReaderDetails.java:45` (`@ManyToMany`) | Reader interests are a join table into the catalogue. |
| `ReaderDetails` → `Reader` | `ReaderDetails.java:29` (`@OneToOne`) | Reader details depend on the user hierarchy. |
| `Book` → `Genre`, `Author` | `…/bookmanagement/model/Book.java:43,45` | Catalogue entities are linked by foreign keys. This coupling stays inside lms-books. |
| Cross-module reporting queries | §2.2 B8 | Queries join tables of three modules, so the modules cannot have separate databases without replacing these queries. |

### 4.1 Module Coupling from Imports

`docs/arqsoft/raw/module_coupling.py` counts import statements between the top-level packages of the monolith. Its output is `docs/arqsoft/raw/module-coupling.md`. The table shows rows that import from columns.

| from \ to | auth | author | book | bootstrapping | configuration | exceptions | external | genre | lending | notification | reader | shared | user |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| auth |  |  |  |  |  |  |  |  |  |  |  |  | 5 |
| author |  |  | 8 |  |  | 3 |  |  |  |  |  | 9 |  |
| book |  | 6 |  |  |  | 5 |  | 5 | 1 |  | 4 | 10 | 2 |
| bootstrapping |  | 2 | 2 |  |  | 1 |  | 4 | 2 |  | 5 | 2 | 4 |
| configuration |  |  |  |  |  |  |  |  | 1 |  |  | 1 | 2 |
| exceptions |  |  |  |  |  |  |  |  |  |  |  |  |  |
| external |  |  |  |  |  |  |  |  |  |  |  |  |  |
| genre |  |  | 6 |  |  | 2 |  |  | 1 |  |  | 5 |  |
| lending |  |  | 4 |  |  | 3 |  |  |  |  | 8 | 10 | 3 |
| notification |  |  |  |  |  |  |  |  | 4 |  |  |  |  |
| reader |  |  |  |  |  | 4 | 1 | 5 | 4 |  |  | 9 | 10 |
| shared |  | 1 | 1 |  |  | 2 |  |  | 1 |  | 1 |  |  |
| user |  |  |  |  |  | 3 |  |  |  |  |  | 9 |  |

The script finds eight direct cycles. Four of them involve `shared`. The others are `author ↔ book`, `book ↔ genre`, `book ↔ lending` and `lending ↔ reader`. The `book ↔ lending` and `lending ↔ reader` cycles cross the boundaries of the decomposition hypothesis (quality-scenarios §1.5) and must be broken by identifier references and messages. The `author ↔ book` and `book ↔ genre` cycles stay inside lms-books. `notification` depends only on `lending`, which supports keeping notifications in the monolith behind lending events. The script counts import statements only; references inside one package and fully qualified names in queries (for example `SpringDataBookRepository.java:23-30`) are not counted.

## 5. Summary of the Assessment

| Concern | Main cause | Driver affected |
|---|---|---|
| Read latency under load | B1, B2, B3 on `GET /api/books?title=`; shared pool with B8 | ASR-PERF |
| Write correctness under concurrency | B5, B6 | ASR-PERF, data integrity |
| Single point of failure | One database and one process for all capabilities (§3) | ASR-AVAIL |
| Horizontal scaling | B5, local file storage, duplicate scheduled jobs (§3.1) | ASR-ELAST |
| Independent deployment | One deployable, one schema, cross-module JPA relations (§4) | ASR-COMPAT (independent evolution of services) |

## 6. Capacity Knee Y

### 6.1 Procedure

| Item | Value |
|---|---|
| Scripts | `performance/load/arq-baseline/knee.sh` (runner), `knee.js` (k6), `knee_summary.py` (per-step table), `stack.sh` (deploy and reset), `stats.sh` (`docker stats` CSV) |
| k6 | `grafana/k6:0.54.0` in a container on the stand-in host, host network |
| Data | Bootstrap data of the monolith (10 books, 8 readers, 1 librarian), reset before each run by removing the stack and its database volume. In `setup()`, k6 registers 150 readers and keeps those that accept one lending (B6 makes some registrations unusable). |
| Mix | 45% `GET /api/books/{isbn}`, 45% `GET /api/books?title=`, 10% `POST /api/lendings` as librarian |
| Profile | Warm-up of 60 s at the first step rate, not counted. Steps of 60 s each at constant arrival rates of 5, 10, 20, 30, 40, 60, 80, 100, 130, 160 and 200 requests per second. |
| Error | Status 0 or status ≥ 500; for the reads, any status other than 200; for `POST /api/lendings`, any status other than 201 or a 403 with a body (a policy denial such as the active-lending limit) |
| Y | The target rate of the first step at which p95 > 500 ms or error rate > 1% (quality-scenarios §1.2). Reported as the median of three runs, with minimum and maximum. |
| Instances | 1 and 2 replicas of `app`, one `db` |
| Output | `performance/results/arq-baseline-knee/<date>-<sha>/x<replicas>/run-<n>/`: `summary.json`, `raw.json.gz`, `steps.md`, `stats.csv`, `k6.log`, `stack.txt`, `command.txt` |

The write share and the policy denials have a consequence: after a registered reader reaches the active-lending limit, further lendings for that reader are denied with 403. The write path then measures the validation part of B7 rather than the insert. This is acceptable for the knee because both parts run the same reads and transaction, and it keeps the data set bounded across steps.

### 6.2 Result

| Replicas | Y run 1 | Y run 2 | Y run 3 | Y median (min–max) | Result directory |
|---|---|---|---|---|---|
| 1 | not reached | not reached | not reached | not reached at 1,200 | `performance/results/arq-baseline-knee/2026-12-31-6a3b13c/x1/` |
| 2 | not reached | not reached | not reached | not reached at 1,200 | `performance/results/arq-baseline-knee/2026-12-31-6a3b13c/x2/` |

The runs used `STEPS=100,200,300,400,500,600,800,1000,1200`, because a first set of runs with the default steps did not reach the knee at 200 requests per second. With the bootstrap data set, the p95 stays at or below 6 ms and the error rate at 0% up to 1,200 requests per second, in every run and with both replica counts. The ten books of the bootstrap data make B1–B3 negligible, and the readers reach the active-lending limit early, so most lending requests become fast policy denials (§6.1). The knee on this data set is therefore above the range that one host can generate and serve, and it does not measure the bottlenecks of §2.2. This knee uses the bootstrap data set of the monolith and is kept as a baseline reference. The value of Y that quality-scenarios §1.2 records and that every Y-relative experiment uses is the knee of the `mono-x1-knee` campaign of #45 on the protocol data set (`docs/arqsoft/performance.md` §2.3). Measured value: **Y = 400 iterations per second** (knee 400 in each of the three runs; `performance/results/arq-compare-mono-x1-knee/2026-12-30-6a3b13c/summary.md`).

## 7. Known Limits of the Measurements

- k6 and the stack share the stand-in host. Results are comparable only with other runs on the same host (#45), not as absolute capacity.
- The data set is small. B1 and B2 grow with catalogue size, so the knee of `GET /api/books?title=` on a production-size catalogue would be lower.
- Three runs per configuration give a limited view of variance.
- B5 can cause write errors at moderate rates with two replicas. If this happens, the step table of `steps.md` shows it in the `create_lending` column, and Y is then limited by a correctness defect, not by capacity. The per-path columns allow both readings.

## 8. Runs

The runs of §3.2 and §6 were made on 2026-12-31. They require the `stand-in-host` lock. The commands, run from the repository root with `DOCKER_HOST` pointing to the stand-in host, are:

```sh
STEPS=100,200,300,400,500,600,800,1000,1200 performance/load/arq-baseline/knee.sh 1
STEPS=100,200,300,400,500,600,800,1000,1200 performance/load/arq-baseline/knee.sh 2
performance/load/arq-baseline/stack.sh down
performance/load/arq-baseline/stack.sh deploy 1
RATE=200 performance/resilience/arq-baseline-db-stop/db-stop.sh 1
performance/load/arq-baseline/stack.sh down
```
