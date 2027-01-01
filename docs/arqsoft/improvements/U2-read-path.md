# U2: book reads under writes (QS-PERF-02)

| Item | Value |
|---|---|
| Quality scenario | QS-PERF-02: p95 of `book_by_isbn` and `books_by_title` in the 1.5 × Y hold of `arq-x2` ≤ 1.25 × the same p95 in `arq-x2-reads` (`docs/arqsoft/performance.md` §3) |
| Current result | `book_by_isbn` 69.9 ms against 9.0 ms (7.7 ×); `books_by_title` 70.0 ms against 9.2 ms |
| Evidence | `performance/results/arq-compare-arq-x2/2026-12-30-d4e4fb2/`, `performance/results/arq-compare-arq-x2-reads/2026-12-31-7bef742/` |
| Branch | `improve/p2-b` |
| Commits | `c3ead58` Cache the book reads of lms-books in a bounded response cache invalidated by catalogue writes and book events; `16327cb` Keep cached book reads for 60 seconds so that the hold of the load profile reuses them |

## 1. Cause

The improvement plan states the cause as "CPU contention between writers and readers on one host; book reads hit the database on every request". A local probe on the existing raw results checked this statement. The probe read only files that already exist; it ran no load.

| Probe | `arq-x2` (with writes) | `arq-x2-reads` (reference) |
|---|---|---|
| Maximum of the summed container CPU % per `docker stats` sample (run-1) | 1,222 | 1,241 |
| Mean of the top quartile of the samples (run-1) | 1,120 | 1,135 |
| Distinct lms-authnusers tasks in `stats.csv` (runs 1, 2, 3) | 10, 10, 10 | 2, 2, 2 |
| Distinct lms-books tasks in `stats.csv` (runs 1, 2, 3) | 2, 2, 2 | 2, 2, 2 |
| Mean CPU % of `books-db` | 15.2 | 9.5 |

Correlation over 10-second buckets of the run-1 hold of `arq-x2` (`raw.json.gz`), between the p95 of `book_by_isbn` and other series:

| Series | Pearson r |
|---|---|
| p95 of `create_lending` | 0.60 |
| p95 of `return_lending` | 0.49 |
| completed `login` requests per bucket | 0.47 |
| p95 of `login` | 0.11 |

Findings:

1. The host reaches about 100 % of its 12 cores in **both** campaigns. CPU saturation alone therefore does not explain the difference, because the reference campaign has the same saturation and a p95 of 9 ms.
2. In `arq-x2`, Swarm replaces each lms-authnusers instance about four times per run (10 tasks for 2 replicas), and in `arq-x2-reads` it replaces none. Each replacement starts a JVM, and a JVM start consumes several cores for some seconds. The bursts of completed logins (failed requests when an instance stops) coincide with the peaks of the book-read p95 (for example 737 ms at 23:28:10 with 1,424 login completions in the bucket).
3. The book-read p95 follows the lending p95 (r = 0.60). Both paths share the gateway and lms-books: each lending cycle makes lms-books consume two lending events and update a copy in `books-db` (`LendingEventsListener`), so `books-db` CPU increases from 9.5 % to 15.2 %.

The confirmed cause has two parts: (a) the restart bursts of lms-authnusers, which is the login cause of U1 and U3 and is owned by Fixer A; (b) the book reads share lms-books and `books-db` with the copy updates of the write path, and every read executes a JPA query, a mapping and a JSON serialization.

## 2. Alternatives

| Option | Pros | Cons | Decision |
|---|---|---|---|
| A. Application response cache in lms-books (Caffeine), invalidated by catalogue writes and by the book events | Removes the database round trip, the JPA mapping and the serialization from most reads; reads no longer compete with the copy updates for `books-db` connections; no change of the stimulus; no new infrastructure | Each replica has its own cache; staleness is possible for changes that publish no event; memory use | **Chosen** |
| B. HTTP caching (`ETag`/`Cache-Control`, conditional GET) | Standard, the `ETag` already exists on `GET /api/books/{isbn}` | The k6 client does not cache and sends no `If-None-Match`; changing it would change the stimulus (guard rail 6), so it has no effect on QS-PERF-02 | Rejected |
| C. CPU reservations for lms-books in `infra/stack/arqsoft.yml` | Declarative | On Docker Swarm, `deploy.resources.reservations.cpus` is used only to place tasks; it sets no CPU share or quota at runtime, so on one node it gives no isolation. Isolation needs `limits` on the noisy service (lms-authnusers), which is outside the files of this fixer | Rejected for lms-books; the limits on lms-authnusers are Fixer A's change |
| D. Shared cache (Redis) or a read model for books | One cache for all replicas | New service on an already saturated host, a new network hop per read, and more operations; larger change than the scenario needs | Rejected |
| E. More lms-books replicas | Simple | Changes the conditions of the comparison (`ARQ_REPLICAS`), and more JVMs add CPU load on the saturated host | Rejected |

Option A is the only change inside the scope of this item that reduces the work of each read in the shared components (lms-books and `books-db`) without a change of the stimulus. It also decouples the reads from `books-db`, which the write path loads.

## 3. Change

New package `services/lms-books/src/main/java/pt/psoft/g1/psoftg1/bookmanagement/infrastructure/cache/`:

| Class | Responsibility |
|---|---|
| `BookReadCacheFilter` | Servlet filter after Spring Security. For `GET /api/books/{isbn}` without a query and `GET /api/books?title=` (title only), it serves a cached response or stores a `200` response (body, content type, `ETag`). A non-`200` response is not stored. After a successful (`< 400`) non-GET request on `/api/books/**`, `/api/authors/**` or `/api/genres/**`, it clears the cache |
| `BookEventsCacheEviction` | Exclusive, auto-delete queue per instance on `lms.events`, bound to `books.book.*` and `books.genre.merged`; clears the cache. This propagates the invalidation to every replica |
| `BookReadCacheConfig` | Caffeine cache, spec `lms.books.read-cache.spec` (default `maximumSize=20000,expireAfterWrite=60s`), and the filter registration on `/api/*` |
| `CachedResponse` | Stored status-200 response |

The filter runs after the security filter chain, so authentication and authorization still apply to every request, and the response of these two endpoints does not depend on the user. New dependency: `com.github.ben-manes.caffeine:caffeine` (version managed by the Spring Boot BOM, 3.3.1). No stack file changed (see option C).

Tests (test-first): `BookReadCacheFilterTest` (10 tests: hit, first body, no cache of failures, title key, other criteria, other resources, invalidation by book and author writes, no invalidation by a rejected write or a write outside the catalogue) and `BookEventsCacheEvictionTest`.

Local checks run (JDK 21, `~/.m2/settings-central.xml`):

| Command (in `services/lms-books`) | Result |
|---|---|
| `sh mvnw test` | 189 tests, 0 failures (includes the Testcontainers messaging tests, which start the full context with the filter and the listener) |
| `sh mvnw -Punit test` | pass |
| `sh mvnw -Ppact-tests test` | pass |
| `sh mvnw checkstyle:check pmd:check` | 0 Checkstyle violations; no PMD violation in the new package |
| `sh mvnw spotless:apply -Dspotless.ratchetFrom=NONE` | no change outside the new files (`spotless:check` with the ratchet needs a normal git checkout; the worktree is not detected by the plugin) |

PIT targets `pt.psoft.g1.psoftg1.*.model.*` only, so the mutation threshold is not affected.

## 4. Expected effect

The seed has 1,000 books, so each replica has at most 2,000 keys. At 1.5 × Y (600 requests per second, 70 % book reads), each replica receives about 210 book reads per second, so a key is requested about six times per 60 s. The expected hit rate in the hold is about 80 % or more. A hit costs no database access and no serialization.

The cache reduces the book-read p95 in both campaigns. It does not remove the restart bursts of lms-authnusers (cause a). QS-PERF-02 is a ratio, so it is expected to pass only together with the change of Fixer A that stops the restarts and limits lms-authnusers. If the restarts remain, the ratio is expected to improve but can stay above 1.25 ×; the improvement plan (§8) accepts this result when it is reported with the measured values and the cause.

## 5. Risks

| Risk | Mitigation |
|---|---|
| Stale data on another replica after an author edit or a photo removal, which publish no `books.book.*` event | Bounded by the 60 s TTL; local writes clear the local cache immediately; the TTL is configurable through `LMS_BOOKS_READ_CACHE_SPEC` |
| Lost invalidation event (broker restart) | TTL bound of 60 s |
| Memory | At most 20,000 small JSON bodies per instance |
| The cache hides a database regression in other measurements | The cache applies only to two endpoints; other paths are unchanged |

## 6. How to verify

Preconditions: integration branch with this change and Fixer A's change, images rebuilt, same conditions as the baseline (k6 image `grafana/k6:0.54.0@sha256:1f40432b…`, Y = 400, READERS = 100, same steps, 3 runs, same host, no other load). New results go to `-improved` folders (plan §3, guard rail 2).

```sh
OUT_DIR="$PWD/performance/results/arq-compare-arq-x2-improved/$(date -u +%Y-%m-%d)-$(git rev-parse --short HEAD)" RUNS=3 Y=400 READERS=100 STEPS=25,50,100,150,200,250,300,400,500,600,800,1000,1200 performance/load/arq-compare/run.sh arq-x2
OUT_DIR="$PWD/performance/results/arq-compare-arq-x2-reads-improved/$(date -u +%Y-%m-%d)-$(git rev-parse --short HEAD)" RUNS=3 MIX=reads Y=400 READERS=100 STEPS=25,50,100,150,200,250,300,400,500,600,800,1000,1200 performance/load/arq-compare/run.sh arq-x2
```

`run.sh` writes to `results/$CAMPAIGN/<date>-<sha>` unless `OUT_DIR` is set (`performance/load/arq-compare/run.sh` line 166); `OUT_DIR` gives the `-improved` folders.

Pass criteria (plan §1, unchanged):

- median p95 of `book_by_isbn` in the 1.5 × Y hold of `arq-x2-improved` ≤ 1.25 × the median p95 of `book_by_isbn` in `arq-x2-reads-improved`;
- the same for `books_by_title`;
- no error increase on the book reads (0.00 % in the baseline).

Additional checks: count of distinct lms-authnusers tasks in each `run-*/stats.csv` (expected 2 if Fixer A's change works), and the lms-arq smoke test for a book update followed by a read (the read must return the new version).

## 7. Cycle 2

Result of cycle 1 (`verification.md` §5): ratio 2.6 × (15.1 / 5.8 ms) with the response cache in place. The cache removes the database work of the reads, so the remaining difference is CPU contention on the host: with writes, the login queue kept lms-authnusers at up to 749 % CPU, and the reads-only campaign has almost no login backlog (login p95 385 ms).

| Alternative | Pros | Cons | Decision |
|---|---|---|---|
| A. Remove the login CPU at its source (verified-password cache, U1 cycle 2, ADR 0011) | Removes the largest CPU consumer of the write mix without caps on any service | Depends on repeated credentials in the workload | **Chosen** (shared with U1/U3) |
| B. CPU limits on lms-authnusers or the lending services | Isolates the readers | Caps the write paths and the login, which U1 measures; a login queue grows again | Rejected |
| C. `Cache-Control`/`ETag` at the gateway | Standard HTTP caching | The k6 client does not cache; no effect without a change of the stimulus | Rejected |
| D. Separate lms-books instances for reads and event consumption | Isolates the copy updates | Needs a new service split and routing; the copy updates are a small CPU share (books-db 2 %) | Rejected |

Change: no lms-books change in cycle 2; commit `6e2e492` (lms-authnusers). Expected effect: the book-read p95 with writes approaches the reads-only p95; a ratio ≤ 1.25 × is possible but not certain, because the lending paths still add load to the gateway, lms-books (events) and RabbitMQ. Risk: if the ratio stays above 1.25 ×, the residual cause is the write traffic on the shared gateway and host, reported as in the plan (§8).

How to verify: the two commands of §6 with new `-improved/<date>-<sha>` folders; pass criteria unchanged (both book-read paths ≤ 1.25 ×, no error increase).
