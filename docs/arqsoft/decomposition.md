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

## 6. Known limits

- Since #39, replicas, account creation and copy status changes are propagated through RabbitMQ (`messaging.md`). Password and username changes are not applied by lms-readers, since they belong to lms-authnusers.
- The reports that #40 does not rebuild stay routed to the monolith and read the monolith database, not the data of the new services.
- The new services have no Jenkins pipeline; `./mvnw verify` is the quality gate.
- Two instances run the `seed` profile at the same time; one instance can fail on a duplicate key and restarts once.
- lms-books, on Spring Boot 4 and Jackson 3, omits the `_links` field of the monolith book view. lms-lendings serializes `_links` explicitly.
