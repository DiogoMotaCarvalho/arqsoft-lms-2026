# Decomposition as running code (issue #38)

This document describes the services that implement the decomposition of `add.md` and the stack `lms-arq` that runs them. Messaging, outbox and events are described in `messaging.md` (#39); the read model follows in #40.

## 1. Services

| Layer | Service | Origin | Database | Instances in `lms-arq` |
|---|---|---|---|---|
| Experience | `services/lms-gateway` | New (Spring Cloud Gateway 2026.0.1) | None | 2 |
| Process | `services/lms-library-process` | New skeleton, saga state table `SAGA_INSTANCE` | PostgreSQL `process` | 2 |
| System | `services/lms-books` | Supplied, plus `BookCopy` | PostgreSQL `books` | 2 |
| System | `services/lms-authnusers` | Supplied, unchanged | PostgreSQL `users` | 2 |
| System | `services/lms-readers` | Monolith `readermanagement` | PostgreSQL `readers` | 2 |
| System | `services/lms-lendings` | Monolith `lendingmanagement` (fines, Standard and Adaptive policies, runtime selection) | PostgreSQL `lendings`, MongoDB (used from #40) | 2 |
| Legacy | Monolith at tag `p2-arqsoft-baseline`, plus the consumer of lending events for notifications (#39) | Unchanged | PostgreSQL `lms` | 1 |

All new services use the package root `pt.psoft.g1.psoftg1`, the layering of lms-books (`api`, `services`, `model`, `repositories`, `infrastructure.repositories.impl`) and the same JWT validation (RSA public key, `roles` claim, `ROLE_` prefix). No service calls another service over HTTP.

## 2. Model changes

| Element | Monolith | Microservices |
|---|---|---|
| `ReaderDetails` → account | `@OneToOne Reader` | `userId` = account username in lms-authnusers (the second part of the JWT subject `id,username`) |
| `ReaderDetails` → genres | `@ManyToMany Genre` | `interestGenreIds`: genre ids; the genre id is the unique genre name, the only genre identifier that lms-books exposes |
| Membership status | None | `ACTIVE`, `CLOSED`, `BLOCKED`; only an `ACTIVE` membership can be closed or blocked |
| `BookCopy` | None | lms-books: copy id `<isbn>-<n>`, isbn, status `AVAILABLE`, `LENT`, `LOST` |
| `Lending` → book, reader | `@ManyToOne Book`, `@ManyToOne ReaderDetails` | Copy id, isbn, book title and reader number, taken from the local replicas |
| Replicas in lms-lendings | None | `COPY_REPLICA` (copy availability) and `READER_REPLICA` (membership status, contacts); filled by events from #39 |
| Reader and lending numbers | `count + 1` per year | Database sequences `reader_number_seq` and `lending_number_seq`, safe with two instances |

`POST /api/lendings` keeps its request (`isbn`, `readerNumber`). lms-lendings selects the first available copy of the isbn from its replica, rejects a reader whose membership is not `ACTIVE` (403) and rejects a book without an available copy (403).

## 3. Route table of lms-gateway

Routes are in `services/lms-gateway/src/main/resources/application.yml`. The lowest order wins.

| Order | Paths | Owner |
|---|---|---|
| 0 | `/api/v1/**` | lms-library-process |
| 5 | `/api/books/top5`, `/api/genres/lendingsPerMonthLastTwelveMonths`, `/api/genres/lendingsAverageDurationPerMonth` | lms-lendings (read model, since #40) |
| 10 | `/api/books/suggestions`, `/api/books/{isbn}/avgDuration`, `/api/authors/top5`, `/api/readers/top5`, `/api/readers/top5ByGenre`, `/api/lendings/averageMonthlyPerReader`, `/api/genres/**` | monolith (reports not rebuilt) |
| 20 | `/api/readers/{year}/{seq}/lendings` | lms-lendings |
| 30 | `/api/readers`, `/api/readers/**` | lms-readers |
| 30 | `/api/lendings`, `/api/lendings/**` | lms-lendings |
| 30 | `/api/books`, `/api/books/**`, `/api/authors`, `/api/authors/**` | lms-books |
| 30 | `/api/public/**`, `/api/admin/users`, `/api/admin/users/**` | lms-authnusers |
| 100 | `/api/**` | monolith (Strangler default) |

`LegacyPathRoutingTest` checks 43 legacy paths against stubbed backends, and checks that the `Authorization` header and the body reach the owner.

## 4. Stack `lms-arq`

`infra/stack/arqsoft.yml` defines the stack. `services/lms-gateway/scripts/arq-stack.sh` creates the secrets (`secrets`), builds the images from the Dockerfiles, the monolith from `MONO_REF` (default `HEAD`) (`build`), deploys and waits for healthy instances (`deploy`) and prints the image ids (`digest`). `seed.sh` seeds the catalogue and the accounts through the gateway with `performance/load/seed.js` and adds two copies per seeded book. lms-readers and lms-lendings seed the protocol data set with the `seed` profile: 500 readers `2025/1` … `2025/500`, 2,000 copy replicas, 500 reader replicas and 2,000 returned lendings `2025/1` … `2025/2000`. `smoke.sh` calls every path family through the gateway.

## 5. Evidence

| Item | Location |
|---|---|
| Smoke test, image ids, seed counts (commit `77c4a03`) | `docs/arqsoft/raw/38-lms-arq/2026-12-29-77c4a03/` |
| Smoke test, image ids (commit `b5e3fd2`) | `docs/arqsoft/raw/38-lms-arq/2026-12-29-b5e3fd2/` |
| Deployment, seed and smoke test, first run of 30 December (commit `4d92188`) | `docs/arqsoft/raw/38-lms-arq/2026-12-30-4d92188/` |
| Deployment, seed and smoke test after the fixes of the saga runs (commit `68a3d16`) | `docs/arqsoft/raw/38-lms-arq/2026-12-30-68a3d16/` |
| Deployment on new volumes, seed and smoke test of the deployed code (commit `7f75b3c`) | `docs/arqsoft/raw/38-lms-arq/2026-12-30-7f75b3c/` |

Each folder holds `stack.txt` (output of `arq-stack.sh deploy`: commit, image tag and image id of each service, replicas), `seed.txt`, `smoke.txt` and `docker-ps.txt` (the containers of the host during the run). The runs are functional runs on the local Docker Desktop Swarm, not capacity measurements; other containers ran on the same host at the same time (`docker-ps.txt`).

### 5.1 Results of 30 December 2026

| Item | Result |
|---|---|
| Deployment | Every application service healthy after 60–70 s; two replicas of each new service, one monolith |
| Seed | 1,000 books and 2,000 copies through the gateway; readers and lendings by the `seed` profile |
| Smoke test | 15 checks, 0 failures, on `4d92188`, `68a3d16` and `7f75b3c` |
| Acceptance of #38 | Met: the stack builds from the repository, deploys, is seeded, and every path family answers through the gateway |

Observations during the runs:

- The Maven wrappers of lms-gateway, lms-lendings, lms-library-process and lms-readers were not executable in Git, so `arq-stack.sh build` stopped. Commit `4d92188` sets the executable bit.
- The volumes of the run of 29 December held the database passwords of the earlier secrets, which no longer existed after the Swarm was initialized again. The services failed with `password authentication failed`. The stack volumes were removed and the data was seeded again.
- The monolith fails its first start when `monolith-db` is not ready yet (`Unable to determine Dialect without JDBC metadata`); Swarm restarts it and the second start succeeds. During an update, this first failure can trigger the rollback of the monolith service; a second `arq-stack.sh deploy` completes it.

## 6. Known limits

- Since #39, replicas, account creation and copy status changes are propagated through RabbitMQ (`messaging.md`). Password and username changes are not applied by lms-readers, since they belong to lms-authnusers.
- The reports that #40 does not rebuild stay routed to the monolith and read the monolith database, not the data of the new services.
- The new services have no Jenkins pipeline; `./mvnw verify` is the quality gate.
- Two instances run the `seed` profile at the same time; one instance can fail on a duplicate key and restarts once.
- lms-books, on Spring Boot 4 and Jackson 3, omits the `_links` field of the monolith book view. lms-lendings serializes `_links` explicitly.

## 7. Critical evaluation

### 7.1 What the running code validates

The stack builds from the repository and every path family answers through the gateway on three commits (§5.1). The same stack is the subject of the measurements of add.md §7: QS-AVAIL-01 and QS-AVAIL-03 are met, the knee of QS-PERF-01 is met, and the peak hold of QS-PERF-01 and QS-PERF-02 are not met. The decomposition is therefore validated for failure isolation and not for capacity on one host (add.md D6.1, D6.3).

### 7.2 Conditions of applicability

- The boundaries follow the bounded contexts of the monolith (add.md §2.2, §8, alternative B). They hold while the stories cross at most two or three contexts; #41, #42 and #43 each need two or three participants.
- Two instances per service are useful for instance failure (QS-AVAIL-01) only when the second instance does not depend on the same failed element. Each service has one database instance (§1), so a database failure still stops its owner.
- The running stack has 21 containers against 3 for the monolith (add.md §7, row Overhead). The decomposition fits only where the memory cost of about 5 × is acceptable (D6.4).

### 7.3 Defects found while running the decomposition

The functional runs exposed defects that the unit and integration tests did not show: non-executable Maven wrappers (`4d92188`), stale passwords in old volumes, and the first-start failure of the monolith that can roll back its update (§5.1). The last one is a risk for QS-AVAIL-02, which has no experiment (add.md D6.6).

### 7.4 Revisit conditions

| Condition | Decision to revisit |
|---|---|
| Most new stories touch both lms-readers and lms-lendings | Alternative C of add.md §8 |
| The memory budget of the host is fixed below the measured 6.9 GiB | Lower JVM heap limits per container first (D6.4); merging services only after that |
| A delivery pipeline per new service is required | §6, third limit; `traceability.md` gap G2 |
| The notification capability changes | The next Strangler step of add.md §9 |
