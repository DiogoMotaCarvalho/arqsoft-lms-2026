# Load Comparison: Monolith ×1, Monolith ×2 and lms-arq ×2

This document defines the load experiment of rubric criterion 2.4 and records its results. The experiment compares the Project 1 monolith (`p2-arqsoft-baseline`) with the re-engineered system `lms-arq` under the same machine, data set, k6 version, workload and peak profile. It evaluates QS-PERF-01 and QS-PERF-02 (quality-scenarios §2.1) and supplies the measured inputs of ADD iteration 6 (add.md §7). The experiment also measures the capacity knee Y on the monolith with the protocol data set, so that assessment §6 can cite this value.

## 1. Configurations

| Configuration | Stack | Application instances | Data stores and infrastructure | Entry point |
|---|---|---|---|---|
| `mono-x1` | `lms-mono` (`infra/stack/monolith.yml`) | 1 × `app` | 1 PostgreSQL | `:8090`, Swarm routing mesh |
| `mono-x2` | `lms-mono` | 2 × `app` | 1 PostgreSQL | `:8090`, Swarm routing mesh |
| `arq-x2` | `lms-arq` (`infra/stack/arqsoft.yml`) | 2 × each of lms-gateway, lms-library-process, lms-books, lms-authnusers, lms-readers, lms-lendings; 1 × legacy monolith (notifications) | 6 PostgreSQL, 1 MongoDB, 1 RabbitMQ | `:8100`, lms-gateway |

Only one stack runs during a campaign. The runner removes both stacks and their volumes before each configuration.

## 2. Method

### 2.1 Fixed Conditions

| Item | Value |
|---|---|
| Host | The stand-in host (ADR 0002). k6 and the stack share the machine. |
| k6 | `grafana/k6:0.54.0@sha256:1f40432b1cbe7234e977f96c362c9bc550a2d2b583d014dd8669fe40d3e9e755`, host network |
| Data set | Protocol seed (`performance/load/seed.js`): 200 authors, 1,000 books (`lib.js` ISBNs and titles), 500 user accounts. `lms-arq` also receives 2 copies per book (`services/lms-gateway/scripts/seed.sh`) and the `seed` profile of lms-readers and lms-lendings (500 readers, 2,000 lendings). |
| Reset | Stack and volumes removed, the stack deployed again and the data set seeded again before each run. A run that overloads the stack therefore cannot affect the next run. |
| Warm-up | 60 s at the low rate of the profile, tagged `phase=warmup`, excluded from every result. |
| Runs | 3 per configuration. Each value is reported as the median, with minimum and maximum. |
| Resources | `docker stats` every 5 s for every container of the stack (`stats.csv`). |
| Disk | The runner aborts before a run if less than 15 GB is free. Raw k6 output is written compressed (`raw.json.gz`). |

### 2.2 Workload

Every k6 iteration executes one of four operations. The operations cover the hot paths of P2-ORCHESTRATION §2.

| Operation | Requests | Share (`MIX=full`) | Share (`MIX=reads`) | Served when |
|---|---|---|---|---|
| `book_by_isbn` | `GET /api/books/{isbn}` (random seeded book), librarian token | 40% | 47% | 200 |
| `books_by_title` | `GET /api/books?title=` (title of a random seeded book), librarian token | 30% | 35% | 200 |
| `login` | `POST /api/public/login` of a k6 reader | 15% | 18% | 200 |
| `lend_and_return` | `POST /api/lendings` as librarian (random seeded book, random k6 reader), then `PATCH /api/lendings/{year}/{seq}` as that reader with the `ETag` of the creation | 15% | 0% | creation 201, or 403/409 with a body (business rule); return 200 |

A 403 with an empty body counts as a server error, because the monolith reports server errors as 403 (assessment §2.2, B9). Every other status, and status 0, counts as an error.

**Lending design.** A lending in `lms-arq` needs an available copy, and the seed creates two copies per book. A workload that only creates lendings would exhaust copies and reader limits within minutes, and the write path would then measure rejections. The workload therefore returns each lending immediately after it creates it. The copy is held for the duration of one request, so with 2,000 copies the probability that two iterations select the same copy at the same time is small. The reader stays below the active-lending limit. `POST /api/lendings` takes a row lock on the reader in lms-lendings, so concurrent lendings for one reader are serialized. The pool of 100 k6 readers spreads this contention. Rejections by a business rule are reported separately (`lms_lending_rejected`), so that the result shows whether the write path measured inserts or rejections.

**Readers.** In `setup()`, k6 registers 100 readers through `POST /api/readers` (an endpoint of both systems) and keeps each reader after one successful lend-and-return cycle, retried for up to 60 s. The retry covers the asynchronous propagation of a new reader to lms-authnusers and lms-lendings in `lms-arq`, and the duplicate reader numbers of the monolith (B6). Setup requests are tagged `phase=setup` and excluded.

**Read-only reference.** QS-PERF-02 compares the read paths with and without the write path. The `arq-x2-reads` campaign runs the same profile with `MIX=reads`.

### 2.3 Profiles

| Profile | Definition | Output |
|---|---|---|
| Knee (`*-knee`) | Steps of 60 s at constant arrival rates of 25, 50, 100, 150, 200, 250, 300, 400, 500, 600, 800, 1,000 and 1,200 iterations per second | Y = target rate of the first step with p95 > 500 ms or errors > 1% (P2-ORCHESTRATION §2), median of 3 runs |
| Peak | Rise from 0.2 × Y to 1.5 × Y in 2 min, hold 5 min, fall to 0.2 × Y in 30 s, hold 5 min (quality-scenarios §1.3) | Separate results for the 1.5 × Y hold (120–420 s), the 0.2 × Y hold (450–750 s) and the whole load phase |

Y is expressed in iterations per second. A `lend_and_return` iteration sends two requests, so the request rate is about 1.15 × the iteration rate with `MIX=full`. The peak campaigns of all configurations use the Y of `mono-x1-knee`.

### 2.4 Evaluation Rules

| Scenario | Measure | Source |
|---|---|---|
| QS-PERF-01 | During the 1.5 × Y hold of `arq-x2`: p95 ≤ 500 ms and errors ≤ 1% | `arq-compare-arq-x2`, hold table, row `all` |
| QS-PERF-01 | Knee of `arq-x2` ≥ 1.25 × knee of `mono-x1` (throughput at the p95 limit) | `arq-compare-arq-x2-knee` and `arq-compare-mono-x1-knee` |
| QS-PERF-02 | p95 of `book_by_isbn` and `books_by_title` in the 1.5 × Y hold of `arq-x2` ≤ 1.25 × the same p95 in `arq-x2-reads` | `arq-compare-arq-x2` and `arq-compare-arq-x2-reads` |
| Overhead | Sum of mean CPU and of memory over the containers, `arq-x2` against `mono-x2` | `stats.csv` tables |

### 2.5 Tools

| File | Role |
|---|---|
| `performance/load/arq-compare/run.sh` | Removes both stacks and their volumes, deploys and seeds one configuration, runs the warm-up and the profile 3 times, samples `docker stats`, writes the summaries |
| `performance/load/arq-compare/compare.js` | k6 workload and profiles |
| `performance/load/arq-compare/compare_summary.py` | Per-run and per-window percentiles, throughput, errors, knee and resource tables from `raw.json.gz` and `stats.csv` |
| `performance/summarize.sh` | ODSOFT summary of the k6 summaries (`summary-k6.md`), reused unchanged |
| `performance/load/arq-compare/report.sh` | Copies the latest summary of each campaign into §4 of this document |
| `performance/load/arq-baseline/stack.sh`, `services/lms-gateway/scripts/arq-stack.sh`, `seed.sh` | Deploy and seed, reused unchanged |

Raw results: `performance/results/arq-compare-<configuration>/<YYYY-MM-DD>-<short-sha>/` with `command.txt`, `deploy.txt`, `run-<n>-summary.json`, `summary.md`, `summary-k6.md`, and per run `run-<n>/raw.json.gz`, `stats.csv`, `instances.txt`, `k6.log`, `command.txt`. The short SHA is the deployed commit: the baseline tag for `lms-mono` and the repository commit for `lms-arq`.

## 3. Procedure

The commands run from the repository root under the `stand-in-host` lock, in this order. `Y` is the median knee of the first campaign.

```sh
performance/load/arq-compare/run.sh mono-x1-knee
performance/load/arq-compare/run.sh mono-x2-knee
performance/load/arq-compare/run.sh arq-x2-knee
Y=<knee of mono-x1> performance/load/arq-compare/run.sh mono-x1
Y=<knee of mono-x1> performance/load/arq-compare/run.sh mono-x2
Y=<knee of mono-x1> SKIP_BUILD=1 performance/load/arq-compare/run.sh arq-x2
Y=<knee of mono-x1> SKIP_BUILD=1 MIX=reads performance/load/arq-compare/run.sh arq-x2
performance/load/arq-compare/report.sh
docker stack rm lms-arq
```

If a knee is not reached at 200 iterations per second, the campaign is repeated with a longer `STEPS` list, and the list is recorded in `command.txt`.

## 4. Results

<!-- results:begin -->
Not measured yet.
<!-- results:end -->

## 5. Analysis

Pending the measurements. The analysis addresses the following points with the values of §4, whether the result is a gain or a regression.

| Point | Question |
|---|---|
| Gateway hop | How much of the p50 difference between `mono-x2` and `arq-x2` at 0.2 × Y comes from the additional network hop and the filters of lms-gateway (add.md R8)? |
| Replicas | Does `mono-x2` raise the knee over `mono-x1`, or do both replicas saturate the single database and the shared CPU? |
| Data ownership | Do the read paths of `arq-x2` keep their p95 when the lending path saturates (QS-PERF-02), because lms-books no longer shares a pool or a schema with lms-lendings? |
| Broker | Do the outbox pollers and the RabbitMQ consumers of the lending events consume CPU that the request paths need at 1.5 × Y? |
| CQRS | The read model in MongoDB serves the lending reports, which the workload does not call. The analysis states this limit and does not attribute a gain to CQRS. |
| Overhead | How many CPU and memory resources does `lms-arq` use at 0.2 × Y compared with `mono-x2` (parsimonious hardware, add.md R5)? |

## 6. Limits

- k6 and all containers share one host. Additional instances compete for the same cores. The results are comparable only with each other, not as absolute capacity.
- `arq-x2` runs 21 containers and `mono-x2` runs 3. The comparison is between the two architectures as deployed on one host, not between equal resource budgets.
- The data sets are equal for the catalogue and the k6 readers. The monolith has no book copies and no seeded lendings; `lms-arq` has 2 copies per book and 2,000 seeded lendings. The lending rules of the two systems therefore differ (copy availability in `lms-arq` only).
- Three runs per configuration give a limited view of variance.
- The workload does not call the process API (sagas) or the reports of the read model. Their cost is not part of this comparison.
