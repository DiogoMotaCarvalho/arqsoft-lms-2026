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
### arq-compare-mono-x1-knee

Raw results: `performance/results/arq-compare-mono-x1-knee/2026-12-30-6a3b13c/`

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

#### run-1

| Step | Target it/s | Requests | Achieved req/s | Dropped iterations | Statuses | p95 ms | Errors % | Over the limits |
|---|---|---|---|---|---|---|---|---|
| 0 | 25 | 1726 | 28.8 | 0 | 200:1500 201:226 | 79 | 0.00 | no |
| 1 | 50 | 3487 | 58.1 | 0 | 200:3000 201:487 | 72 | 0.00 | no |
| 2 | 100 | 6902 | 115.0 | 0 | 200:5999 201:902 409:1 | 71 | 0.01 | no |
| 3 | 150 | 10281 | 171.3 | 0 | 200:8993 201:1287 409:1 | 71 | 0.01 | no |
| 4 | 200 | 13822 | 230.4 | 0 | 200:11989 201:1824 409:9 | 72 | 0.07 | no |
| 5 | 250 | 17180 | 286.3 | 0 | 200:14955 201:2185 409:40 | 72 | 0.23 | no |
| 6 | 300 | 20519 | 342.0 | 0 | 200:17849 201:2522 409:148 | 73 | 0.72 | no |
| 7 | 400 | 27165 | 452.8 | 0 | 200:23526 201:3171 409:468 | 77 | 1.72 | yes |
| 8 | 500 | 33553 | 559.2 | 0 | 200:29056 201:3560 409:937 | 128 | 2.79 | yes |
| 9 | 600 | 34385 | 573.1 | 2491 | 200:29656 201:3403 403:72 409:1254 | 4047 | 3.67 | yes |
| 10 | 800 | 43880 | 731.3 | 4861 | 0:32810 200:9549 201:741 403:587 409:193 | 5031 | 75.21 | yes |
| 11 | 1000 | 60001 | 1000.0 | 0 | 0:60001 | 0 | 100.00 | yes |
| 12 | 1200 | 72001 | 1200.0 | 0 | 0:72001 | 0 | 100.00 | yes |

#### run-2

| Step | Target it/s | Requests | Achieved req/s | Dropped iterations | Statuses | p95 ms | Errors % | Over the limits |
|---|---|---|---|---|---|---|---|---|
| 0 | 25 | 1740 | 29.0 | 0 | 200:1500 201:240 | 81 | 0.00 | no |
| 1 | 50 | 3478 | 58.0 | 0 | 200:3000 201:478 | 71 | 0.00 | no |
| 2 | 100 | 6887 | 114.8 | 0 | 200:6000 201:887 | 70 | 0.00 | no |
| 3 | 150 | 10321 | 172.0 | 0 | 200:8998 201:1323 | 71 | 0.00 | no |
| 4 | 200 | 13790 | 229.8 | 0 | 200:11987 201:1792 409:11 | 72 | 0.08 | no |
| 5 | 250 | 17223 | 287.1 | 0 | 200:14971 201:2224 409:28 | 72 | 0.16 | no |
| 6 | 300 | 20594 | 343.2 | 0 | 200:17874 201:2598 409:122 | 73 | 0.59 | no |
| 7 | 400 | 27059 | 451.0 | 0 | 200:23521 201:3063 409:475 | 78 | 1.76 | yes |
| 8 | 500 | 33573 | 559.5 | 0 | 200:29012 201:3590 409:971 | 116 | 2.89 | yes |
| 9 | 600 | 35157 | 586.0 | 2159 | 200:30396 201:3499 403:36 409:1226 | 3513 | 3.51 | yes |
| 10 | 800 | 38857 | 647.6 | 10450 | 0:18700 200:17371 201:1305 403:1146 409:335 | 7807 | 48.99 | yes |
| 11 | 1000 | 59999 | 1000.0 | 0 | 0:59999 | 0 | 100.00 | yes |
| 12 | 1200 | 71999 | 1200.0 | 0 | 0:71999 | 0 | 100.00 | yes |

#### run-3

| Step | Target it/s | Requests | Achieved req/s | Dropped iterations | Statuses | p95 ms | Errors % | Over the limits |
|---|---|---|---|---|---|---|---|---|
| 0 | 25 | 1744 | 29.1 | 0 | 200:1500 201:244 | 80 | 0.00 | no |
| 1 | 50 | 3448 | 57.5 | 0 | 200:3000 201:448 | 70 | 0.00 | no |
| 2 | 100 | 6927 | 115.5 | 0 | 200:6000 201:927 | 70 | 0.00 | no |
| 3 | 150 | 10335 | 172.2 | 0 | 200:8998 201:1337 | 71 | 0.00 | no |
| 4 | 200 | 13764 | 229.4 | 0 | 200:11991 201:1766 409:7 | 72 | 0.05 | no |
| 5 | 250 | 17114 | 285.2 | 0 | 200:14962 201:2115 409:37 | 72 | 0.22 | no |
| 6 | 300 | 20541 | 342.4 | 0 | 200:17848 201:2545 409:148 | 73 | 0.72 | no |
| 7 | 400 | 27160 | 452.7 | 0 | 200:23534 201:3166 409:460 | 77 | 1.69 | yes |
| 8 | 500 | 33443 | 557.4 | 0 | 200:28964 201:3484 409:995 | 396 | 2.98 | yes |
| 9 | 600 | 34576 | 576.3 | 2443 | 200:29780 201:3483 403:84 409:1229 | 3997 | 3.58 | yes |
| 10 | 800 | 42596 | 709.9 | 6154 | 0:30541 200:10392 201:749 403:726 409:188 | 5968 | 72.14 | yes |
| 11 | 1000 | 60001 | 1000.0 | 0 | 0:60001 | 0 | 100.00 | yes |
| 12 | 1200 | 71999 | 1200.0 | 0 | 0:71999 | 0 | 100.00 | yes |

Latency-only knee per run (p95 > 500 ms, errors ignored): 600, 600, 600

Knee per run: 400, 400, 400

Y (median knee): 400

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 342 | 19.2 | 91.3 | 1148 | 4000 |
| lms-mono_app | 314 | 334.0 | 850.7 | 498 | 744 |
| lms-mono_db | 342 | 40.5 | 176.8 | 59 | 81 |

Total of the mean CPU % over the services: 393.7

### arq-compare-mono-x2-knee

Raw results: `performance/results/arq-compare-mono-x2-knee/2026-12-30-6a3b13c/`

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

#### run-1

| Step | Target it/s | Requests | Achieved req/s | Dropped iterations | Statuses | p95 ms | Errors % | Over the limits |
|---|---|---|---|---|---|---|---|---|
| 0 | 25 | 1729 | 28.8 | 0 | 200:1500 201:229 | 79 | 0.00 | no |
| 1 | 50 | 3453 | 57.5 | 0 | 200:2998 201:454 409:1 | 75 | 0.03 | no |
| 2 | 100 | 6877 | 114.6 | 0 | 200:5996 201:881 | 72 | 0.00 | no |
| 3 | 150 | 10255 | 170.9 | 0 | 200:8991 201:1258 409:6 | 72 | 0.06 | no |
| 4 | 200 | 13842 | 230.7 | 0 | 200:11973 201:1845 409:24 | 73 | 0.17 | no |
| 5 | 250 | 17242 | 287.4 | 0 | 200:14954 201:2246 409:42 | 73 | 0.24 | no |
| 6 | 300 | 20651 | 344.2 | 0 | 200:17845 201:2654 409:152 | 73 | 0.74 | no |
| 7 | 400 | 27110 | 451.8 | 0 | 200:23438 201:3115 409:557 | 78 | 2.05 | yes |
| 8 | 500 | 33281 | 554.7 | 0 | 200:28810 201:3293 409:1178 | 106 | 3.54 | yes |
| 9 | 600 | 37341 | 622.4 | 555 | 200:32134 201:2858 403:3 409:2346 | 2226 | 6.29 | yes |
| 10 | 800 | 36063 | 601.0 | 12574 | 0:3902 200:27651 201:2272 403:453 409:1785 | 8366 | 15.76 | yes |
| 11 | 1000 | 60001 | 1000.0 | 0 | 0:60001 | 0 | 100.00 | yes |
| 12 | 1200 | 72001 | 1200.0 | 0 | 0:72001 | 0 | 100.00 | yes |

#### run-2

| Step | Target it/s | Requests | Achieved req/s | Dropped iterations | Statuses | p95 ms | Errors % | Over the limits |
|---|---|---|---|---|---|---|---|---|
| 0 | 25 | 1756 | 29.3 | 0 | 200:1500 201:256 | 78 | 0.00 | no |
| 1 | 50 | 3465 | 57.8 | 0 | 200:3000 201:465 | 72 | 0.00 | no |
| 2 | 100 | 6898 | 115.0 | 0 | 200:6000 201:898 | 72 | 0.00 | no |
| 3 | 150 | 10339 | 172.3 | 0 | 200:8998 201:1341 | 72 | 0.00 | no |
| 4 | 200 | 13777 | 229.6 | 0 | 200:11994 201:1778 409:5 | 72 | 0.04 | no |
| 5 | 250 | 17211 | 286.9 | 0 | 200:14948 201:2213 409:50 | 73 | 0.29 | no |
| 6 | 300 | 20579 | 343.0 | 0 | 200:17817 201:2584 409:178 | 73 | 0.86 | no |
| 7 | 400 | 27142 | 452.4 | 0 | 200:23432 201:3150 409:560 | 79 | 2.06 | yes |
| 8 | 500 | 33308 | 555.1 | 0 | 200:28728 201:3317 409:1263 | 109 | 3.79 | yes |
| 9 | 600 | 37749 | 629.1 | 467 | 200:32426 201:2943 403:1 409:2379 | 2402 | 6.31 | yes |
| 10 | 800 | 35019 | 583.6 | 11401 | 0:32 200:30158 201:2403 403:453 409:1973 | 7913 | 5.76 | yes |
| 11 | 1000 | 56858 | 947.6 | 3147 | 0:56816 200:38 201:4 | 0 | 99.93 | yes |
| 12 | 1200 | 71999 | 1200.0 | 0 | 0:71999 | 0 | 100.00 | yes |

#### run-3

| Step | Target it/s | Requests | Achieved req/s | Dropped iterations | Statuses | p95 ms | Errors % | Over the limits |
|---|---|---|---|---|---|---|---|---|
| 0 | 25 | 1730 | 28.8 | 0 | 200:1500 201:230 | 79 | 0.00 | no |
| 1 | 50 | 3455 | 57.6 | 0 | 200:2998 201:457 | 73 | 0.00 | no |
| 2 | 100 | 6903 | 115.0 | 0 | 200:6000 201:903 | 71 | 0.00 | no |
| 3 | 150 | 10396 | 173.3 | 0 | 200:8999 201:1396 409:1 | 72 | 0.01 | no |
| 4 | 200 | 13797 | 229.9 | 0 | 200:11989 201:1798 409:10 | 72 | 0.07 | no |
| 5 | 250 | 17216 | 286.9 | 0 | 200:14930 201:2218 409:68 | 73 | 0.39 | no |
| 6 | 300 | 20500 | 341.7 | 0 | 200:17849 201:2502 409:149 | 73 | 0.73 | no |
| 7 | 400 | 27017 | 450.3 | 0 | 200:23492 201:3020 409:505 | 78 | 1.87 | yes |
| 8 | 500 | 33359 | 556.0 | 0 | 200:28833 201:3368 409:1158 | 101 | 3.47 | yes |
| 9 | 600 | 37636 | 627.3 | 409 | 200:32401 201:2840 409:2395 | 2238 | 6.37 | yes |
| 10 | 800 | 34904 | 581.7 | 11557 | 0:799 200:29290 201:2458 403:526 409:1831 | 7494 | 7.57 | yes |
| 11 | 1000 | 60001 | 1000.0 | 0 | 0:60001 | 0 | 100.00 | yes |
| 12 | 1200 | 72002 | 1200.0 | 0 | 0:72002 | 0 | 100.00 | yes |

Latency-only knee per run (p95 > 500 ms, errors ignored): 600, 600, 600

Knee per run: 400, 400, 400

Y (median knee): 400

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 341 | 19.8 | 212.8 | 988 | 3850 |
| lms-mono_app | 639 | 197.6 | 751.2 | 507 | 888 |
| lms-mono_db | 342 | 47.5 | 204.5 | 83 | 107 |

Total of the mean CPU % over the services: 264.9

### arq-compare-arq-x2-knee

Raw results: `performance/results/arq-compare-arq-x2-knee/2026-12-30-f4a5030/`

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

#### run-1

| Step | Target it/s | Requests | Achieved req/s | Dropped iterations | Statuses | p95 ms | Errors % | Over the limits |
|---|---|---|---|---|---|---|---|---|
| 0 | 25 | 1724 | 28.7 | 0 | 200:1499 201:225 | 74 | 0.00 | no |
| 1 | 50 | 3406 | 56.8 | 0 | 200:3000 201:406 | 72 | 0.00 | no |
| 2 | 100 | 6927 | 115.5 | 0 | 200:6000 201:927 | 74 | 0.00 | no |
| 3 | 150 | 10338 | 172.3 | 0 | 200:8997 201:1341 | 74 | 0.00 | no |
| 4 | 200 | 13724 | 228.7 | 0 | 200:11997 201:1727 | 74 | 0.00 | no |
| 5 | 250 | 17279 | 288.0 | 0 | 200:14996 201:2282 409:1 | 77 | 0.01 | no |
| 6 | 300 | 20703 | 345.1 | 0 | 200:17994 201:2706 409:3 | 80 | 0.01 | no |
| 7 | 400 | 27561 | 459.4 | 0 | 200:23988 201:3569 409:4 | 130 | 0.02 | no |
| 8 | 500 | 34175 | 569.6 | 0 | 200:29738 201:4413 409:24 | 1903 | 0.08 | yes |
| 9 | 600 | 36300 | 605.0 | 3146 | 200:29957 201:4740 403:46 409:56 500:1471 504:30 | 13192 | 4.29 | yes |
| 10 | 800 | 45054 | 750.9 | 6461 | 200:33824 201:5123 403:682 409:77 500:5348 | 4119 | 12.13 | yes |
| 11 | 1000 | 33654 | 560.9 | 25223 | 200:26265 201:1905 403:2823 409:15 500:2277 504:369 | 14465 | 7.96 | yes |
| 12 | 1200 | 51063 | 851.0 | 18488 | 200:35786 201:153 403:1278 409:1 500:13845 | 5102 | 27.14 | yes |

#### run-2

| Step | Target it/s | Requests | Achieved req/s | Dropped iterations | Statuses | p95 ms | Errors % | Over the limits |
|---|---|---|---|---|---|---|---|---|
| 0 | 25 | 1724 | 28.7 | 0 | 200:1500 201:224 | 75 | 0.00 | no |
| 1 | 50 | 3431 | 57.2 | 0 | 200:3000 201:431 | 73 | 0.00 | no |
| 2 | 100 | 6894 | 114.9 | 0 | 200:6000 201:894 | 74 | 0.00 | no |
| 3 | 150 | 10327 | 172.1 | 0 | 200:8999 201:1328 | 73 | 0.00 | no |
| 4 | 200 | 13763 | 229.4 | 0 | 200:11994 201:1768 403:1 | 74 | 0.00 | no |
| 5 | 250 | 17264 | 287.7 | 0 | 200:14995 201:2266 403:1 409:2 | 79 | 0.02 | no |
| 6 | 300 | 20745 | 345.8 | 0 | 200:17999 201:2745 409:1 | 86 | 0.00 | no |
| 7 | 400 | 27534 | 458.9 | 0 | 200:23963 201:3562 409:9 | 215 | 0.04 | no |
| 8 | 500 | 33427 | 557.1 | 401 | 200:28869 201:4511 403:1 409:28 500:18 | 4956 | 0.14 | yes |
| 9 | 600 | 36980 | 616.3 | 2344 | 200:30025 201:5015 403:6 409:48 500:1885 504:1 | 3985 | 5.25 | yes |
| 10 | 800 | 46340 | 772.3 | 6109 | 200:35384 201:5438 403:377 409:79 500:5027 504:35 | 9155 | 11.17 | yes |
| 11 | 1000 | 46475 | 774.6 | 13393 | 200:36443 201:2950 403:3112 409:30 500:3421 504:519 | 16240 | 8.58 | yes |
| 12 | 1200 | 53551 | 892.5 | 17589 | 200:38205 201:71 403:1573 500:13702 | 10253 | 25.59 | yes |

#### run-3

| Step | Target it/s | Requests | Achieved req/s | Dropped iterations | Statuses | p95 ms | Errors % | Over the limits |
|---|---|---|---|---|---|---|---|---|
| 0 | 25 | 1715 | 28.6 | 0 | 200:1500 201:215 | 74 | 0.00 | no |
| 1 | 50 | 3444 | 57.4 | 0 | 200:2999 201:445 | 71 | 0.00 | no |
| 2 | 100 | 6852 | 114.2 | 0 | 200:5997 201:855 | 72 | 0.00 | no |
| 3 | 150 | 10312 | 171.9 | 0 | 200:8997 201:1314 409:1 | 73 | 0.01 | no |
| 4 | 200 | 13790 | 229.8 | 0 | 200:11998 201:1792 | 74 | 0.00 | no |
| 5 | 250 | 17270 | 287.8 | 0 | 200:14997 201:2272 409:1 | 75 | 0.01 | no |
| 6 | 300 | 20681 | 344.7 | 0 | 200:17996 201:2684 409:1 | 81 | 0.00 | no |
| 7 | 400 | 27483 | 458.1 | 0 | 200:23984 201:3490 403:1 409:8 | 145 | 0.03 | no |
| 8 | 500 | 34116 | 568.6 | 0 | 200:29638 201:4459 403:1 409:18 | 2790 | 0.06 | yes |
| 9 | 600 | 40568 | 676.1 | 517 | 200:31364 201:5292 403:2 409:68 500:3842 | 2080 | 9.64 | yes |
| 10 | 800 | 46673 | 777.9 | 5475 | 200:36441 201:5479 403:222 409:72 500:4148 504:311 | 13442 | 9.77 | yes |
| 11 | 1000 | 50920 | 848.7 | 8107 | 200:37706 201:1305 403:5329 409:5 500:6575 | 6099 | 12.95 | yes |
| 12 | 1200 | 56894 | 948.2 | 14046 | 200:40811 201:13 403:504 500:15432 504:134 | 9331 | 27.36 | yes |

Latency-only knee per run (p95 > 500 ms, errors ignored): 500, 500, 500

Knee per run: 500, 500, 500

Y (median knee): 500

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 361 | 27.5 | 238.4 | 762 | 3322 |
| lms-arq_books-db | 362 | 18.0 | 71.6 | 87 | 150 |
| lms-arq_lendings-db | 362 | 43.2 | 295.0 | 101 | 199 |
| lms-arq_lendings-mongo | 362 | 16.6 | 111.6 | 133 | 303 |
| lms-arq_lms-authnusers | 712 | 119.0 | 536.1 | 435 | 588 |
| lms-arq_lms-books | 724 | 27.0 | 128.8 | 546 | 1059 |
| lms-arq_lms-gateway | 724 | 21.3 | 140.3 | 415 | 1875 |
| lms-arq_lms-lendings | 721 | 32.8 | 233.9 | 557 | 1624 |
| lms-arq_lms-library-process | 724 | 1.5 | 18.7 | 367 | 378 |
| lms-arq_lms-readers | 724 | 1.5 | 51.5 | 423 | 445 |
| lms-arq_monolith | 362 | 8.7 | 57.9 | 454 | 468 |
| lms-arq_monolith-db | 362 | 4.1 | 24.4 | 52 | 73 |
| lms-arq_process-db | 362 | 0.4 | 5.1 | 58 | 58 |
| lms-arq_rabbitmq | 361 | 23.4 | 138.3 | 189 | 372 |
| lms-arq_readers-db | 362 | 0.4 | 8.1 | 61 | 61 |
| lms-arq_users-db | 362 | 1.3 | 10.4 | 61 | 70 |

Total of the mean CPU % over the services: 346.7

### arq-compare-mono-x1

Raw results: `performance/results/arq-compare-mono-x1/2026-12-30-6a3b13c/`

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

#### Hold at 1.5 × Y (120 s to 420 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 180929 (179248 to 181170) | 1449.3 (1430.0 to 1501.2) | 2219.4 (2216.6 to 2234.1) | 2558.5 (2550.2 to 2570.8) | 3.20 (3.16 to 3.29) |
| book_by_isbn | 64954 (64363 to 65191) | 1443.2 (1419.6 to 1489.5) | 2205.6 (2200.1 to 2212.7) | 2535.0 (2530.3 to 2554.4) | 0.00 (0.00 to 0.00) |
| books_by_title | 48682 (48335 to 48756) | 1440.3 (1418.8 to 1490.7) | 2205.5 (2202.6 to 2226.6) | 2541.6 (2541.5 to 2554.1) | 0.00 (0.00 to 0.00) |
| login | 24546 (24379 to 24608) | 1513.1 (1490.0 to 1563.9) | 2284.4 (2273.7 to 2287.6) | 2616.4 (2611.6 to 2627.4) | 0.00 (0.00 to 0.00) |
| create_lending | 24260 (24015 to 24380) | 1464.7 (1450.9 to 1512.6) | 2230.0 (2225.7 to 2246.3) | 2559.8 (2552.8 to 2589.0) | 23.93 (23.65 to 24.50) |
| return_lending | 18305 (18156 to 18417) | 1386.4 (1371.3 to 1461.9) | 2200.8 (2188.0 to 2207.3) | 2531.4 (2529.2 to 2545.0) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 603.1 (597.5 to 603.9)

#### Hold at 0.2 × Y (450 s to 750 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 27594 (27578 to 27645) | 1.1 (1.1 to 1.1) | 71.7 (71.6 to 71.9) | 75.6 (75.2 to 75.8) | 0.08 (0.04 to 0.09) |
| book_by_isbn | 9594 (9576 to 9678) | 0.9 (0.8 to 0.9) | 1.5 (1.5 to 1.5) | 2.6 (2.6 to 3.1) | 0.00 (0.00 to 0.00) |
| books_by_title | 7237 (7124 to 7290) | 1.0 (0.9 to 1.0) | 1.6 (1.6 to 1.6) | 3.0 (2.5 to 3.3) | 0.00 (0.00 to 0.00) |
| login | 3585 (3427 to 3614) | 71.0 (71.0 to 71.0) | 76.9 (76.3 to 76.9) | 83.8 (83.4 to 86.1) | 0.00 (0.00 to 0.00) |
| create_lending | 3605 (3601 to 3669) | 35.3 (34.9 to 35.4) | 43.1 (42.6 to 43.3) | 53.1 (53.0 to 54.4) | 0.61 (0.31 to 0.68) |
| return_lending | 3594 (3579 to 3644) | 1.8 (1.7 to 1.8) | 2.3 (2.3 to 2.4) | 3.5 (3.4 to 3.5) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 92.0 (91.9 to 92.2)

#### Whole load phase (rise, peak, fall and low)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 267072 (265230 to 267174) | 1169.6 (1126.7 to 1285.0) | 2156.1 (2150.2 to 2167.0) | 2496.3 (2496.0 to 2502.0) | 2.46 (2.45 to 2.56) |
| book_by_isbn | 95053 (94618 to 95544) | 1194.4 (1149.6 to 1281.8) | 2144.8 (2137.4 to 2152.1) | 2481.4 (2478.6 to 2486.6) | 0.00 (0.00 to 0.00) |
| books_by_title | 71157 (71109 to 71520) | 1195.3 (1148.5 to 1285.2) | 2148.5 (2135.6 to 2158.9) | 2488.5 (2482.7 to 2493.2) | 0.00 (0.00 to 0.00) |
| login | 35674 (35632 to 35880) | 1274.7 (1237.7 to 1366.3) | 2218.9 (2214.9 to 2233.0) | 2568.4 (2565.3 to 2569.5) | 0.00 (0.00 to 0.00) |
| create_lending | 35483 (35198 to 35979) | 1191.6 (1183.3 to 1313.4) | 2171.7 (2164.3 to 2177.8) | 2507.1 (2504.8 to 2517.2) | 18.54 (18.44 to 19.01) |
| return_lending | 28893 (28631 to 29105) | 620.4 (620.1 to 1037.0) | 2118.0 (2112.1 to 2134.3) | 2463.5 (2443.2 to 2472.2) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 356.1 (353.6 to 356.2)

Lendings answered 403 or 409 with a body (%): 18.66 (18.57 to 19.11). A 409 is an integrity or version conflict and is counted as an error in the tables; a 403 with a body is a business rule and is counted as served.

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 330 | 14.9 | 91.4 | 527 | 756 |
| lms-mono_app | 333 | 428.4 | 894.6 | 573 | 647 |
| lms-mono_db | 333 | 71.8 | 253.6 | 70 | 84 |

Total of the mean CPU % over the services: 515.1

### arq-compare-mono-x2

Raw results: `performance/results/arq-compare-mono-x2/2026-12-30-6a3b13c/`

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

#### Hold at 1.5 × Y (120 s to 420 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 192967 (190738 to 193058) | 211.5 (164.6 to 234.3) | 2122.8 (1899.1 to 2241.5) | 2953.7 (2750.3 to 3077.4) | 5.25 (5.21 to 5.43) |
| book_by_isbn | 70489 (69817 to 71087) | 179.7 (126.0 to 206.2) | 2106.2 (1886.9 to 2215.6) | 2951.6 (2730.4 to 3016.2) | 0.00 (0.00 to 0.00) |
| books_by_title | 53010 (52514 to 53139) | 182.3 (128.8 to 206.0) | 2100.2 (1896.2 to 2221.7) | 2937.7 (2752.1 to 3099.1) | 0.00 (0.00 to 0.00) |
| login | 26516 (26156 to 26541) | 345.7 (292.2 to 376.3) | 2207.7 (1931.5 to 2356.0) | 2987.2 (2824.9 to 3146.4) | 0.00 (0.00 to 0.00) |
| create_lending | 26341 (26197 to 26587) | 222.9 (166.1 to 257.5) | 2168.0 (1969.2 to 2283.6) | 2986.4 (2800.3 to 3135.2) | 38.74 (37.93 to 39.42) |
| return_lending | 16003 (15910 to 16456) | 70.6 (50.0 to 80.5) | 2004.5 (1778.2 to 2174.6) | 2822.0 (2658.3 to 2990.9) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 643.2 (635.8 to 643.5)

#### Hold at 0.2 × Y (450 s to 750 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 27566 (27515 to 27617) | 1.4 (1.4 to 1.5) | 72.0 (71.9 to 72.4) | 75.7 (75.6 to 76.1) | 0.05 (0.03 to 0.06) |
| book_by_isbn | 9609 (9523 to 9693) | 1.1 (1.1 to 1.1) | 1.7 (1.7 to 1.9) | 2.9 (2.8 to 3.2) | 0.00 (0.00 to 0.00) |
| books_by_title | 7196 (7170 to 7324) | 1.2 (1.2 to 1.2) | 1.9 (1.8 to 2.0) | 3.4 (3.0 to 3.6) | 0.00 (0.00 to 0.00) |
| login | 3556 (3528 to 3659) | 71.3 (71.2 to 71.7) | 76.9 (76.5 to 77.2) | 84.8 (84.6 to 85.3) | 0.00 (0.00 to 0.00) |
| create_lending | 3581 (3534 to 3625) | 33.3 (33.1 to 33.6) | 41.7 (40.7 to 42.7) | 52.7 (49.8 to 59.2) | 0.42 (0.25 to 0.48) |
| return_lending | 3566 (3517 to 3617) | 2.0 (2.0 to 2.0) | 2.7 (2.7 to 3.0) | 4.1 (3.8 to 5.4) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 91.9 (91.7 to 92.1)

#### Whole load phase (rise, peak, fall and low)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 278929 (276900 to 279012) | 71.5 (62.3 to 72.3) | 1998.0 (1739.0 to 2100.0) | 2857.3 (2691.0 to 2961.4) | 4.04 (4.03 to 4.18) |
| book_by_isbn | 100822 (100143 to 101310) | 15.7 (12.4 to 20.4) | 1990.7 (1735.2 to 2087.5) | 2850.2 (2671.7 to 2919.7) | 0.00 (0.00 to 0.00) |
| books_by_title | 75784 (75273 to 76048) | 16.3 (13.1 to 21.3) | 1989.5 (1736.4 to 2101.7) | 2843.8 (2703.8 to 2971.7) | 0.00 (0.00 to 0.00) |
| login | 37887 (37406 to 38054) | 181.2 (170.1 to 187.7) | 2092.8 (1799.7 to 2203.1) | 2926.2 (2749.3 to 3062.3) | 0.00 (0.00 to 0.00) |
| create_lending | 37752 (37524 to 37828) | 57.7 (53.0 to 64.1) | 2057.9 (1815.0 to 2148.8) | 2910.4 (2749.9 to 3027.8) | 30.05 (29.75 to 30.60) |
| return_lending | 26250 (26243 to 26517) | 8.0 (7.5 to 8.0) | 1756.3 (1536.0 to 1840.9) | 2712.6 (2520.2 to 2836.8) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 371.9 (369.2 to 372.0)

Lendings answered 403 or 409 with a body (%): 30.06 (29.76 to 30.61). A 409 is an integrity or version conflict and is counted as an error in the tables; a 403 with a body is a business rule and is counted as served.

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 329 | 14.8 | 53.6 | 423 | 761 |
| lms-mono_app | 662 | 238.5 | 556.1 | 664 | 866 |
| lms-mono_db | 331 | 71.5 | 224.1 | 101 | 113 |

Total of the mean CPU % over the services: 324.8

### arq-compare-arq-x2

Raw results: `performance/results/arq-compare-arq-x2/2026-12-30-d4e4fb2/`

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

#### Hold at 1.5 × Y (120 s to 420 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 189475 (176245 to 197919) | 17.8 (13.6 to 21.8) | 6948.2 (4816.3 to 11502.2) | 17482.4 (14955.9 to 18438.3) | 7.17 (4.22 to 7.40) |
| book_by_isbn | 66203 (61640 to 68667) | 9.8 (7.5 to 11.7) | 69.9 (54.3 to 102.0) | 173.1 (165.0 to 323.0) | 0.00 (0.00 to 0.00) |
| books_by_title | 49238 (46250 to 52021) | 10.1 (7.9 to 12.1) | 70.0 (55.1 to 103.4) | 172.5 (165.4 to 330.6) | 0.00 (0.00 to 0.00) |
| login | 24971 (22210 to 25771) | 4083.8 (2078.2 to 9608.6) | 18174.2 (16724.9 to 20192.0) | 21383.9 (21071.9 to 27429.8) | 53.46 (32.71 to 55.76) |
| create_lending | 24646 (23148 to 25854) | 58.8 (39.9 to 64.7) | 316.1 (264.2 to 431.7) | 516.9 (491.2 to 922.3) | 0.83 (0.61 to 0.92) |
| return_lending | 24417 (22997 to 25606) | 22.8 (16.2 to 26.1) | 167.7 (133.8 to 263.6) | 332.4 (274.9 to 677.8) | 0.14 (0.11 to 0.16) |

Throughput (requests per second): 631.6 (587.5 to 659.7)

#### Hold at 0.2 × Y (450 s to 750 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 27588 (27571 to 27655) | 2.8 (2.7 to 2.8) | 72.9 (72.2 to 73.1) | 79.6 (78.3 to 80.6) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 9578 (9563 to 9760) | 2.2 (2.1 to 2.3) | 4.2 (4.0 to 4.5) | 7.8 (7.7 to 8.4) | 0.00 (0.00 to 0.00) |
| books_by_title | 7225 (7172 to 7250) | 2.3 (2.2 to 2.3) | 4.4 (4.1 to 4.4) | 7.4 (7.2 to 9.7) | 0.00 (0.00 to 0.00) |
| login | 3608 (3414 to 3614) | 72.0 (71.5 to 72.3) | 83.8 (80.2 to 84.2) | 102.6 (93.5 to 119.4) | 0.00 (0.00 to 0.00) |
| create_lending | 3589 (3574 to 3654) | 13.5 (12.5 to 13.8) | 20.4 (19.6 to 20.9) | 31.4 (28.6 to 34.5) | 0.00 (0.00 to 0.03) |
| return_lending | 3588 (3573 to 3652) | 3.2 (3.1 to 3.2) | 6.4 (6.2 to 6.4) | 10.3 (10.3 to 12.2) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 92.0 (91.9 to 92.2)

#### Whole load phase (rise, peak, fall and low)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 274664 (260139 to 283441) | 13.2 (10.5 to 15.4) | 3472.0 (2053.9 to 9462.0) | 16524.0 (13840.1 to 17419.5) | 5.33 (3.10 to 5.48) |
| book_by_isbn | 95899 (90698 to 98523) | 7.3 (5.9 to 8.5) | 55.8 (42.6 to 78.3) | 139.0 (120.2 to 258.5) | 0.00 (0.00 to 0.00) |
| books_by_title | 71823 (67837 to 74324) | 7.7 (6.2 to 8.9) | 55.9 (44.1 to 78.5) | 138.9 (126.6 to 266.2) | 0.00 (0.00 to 0.00) |
| login | 35736 (33770 to 36808) | 2033.8 (2010.4 to 6040.0) | 18271.0 (15208.3 to 18668.5) | 21383.6 (20578.8 to 26029.6) | 40.26 (23.32 to 41.43) |
| create_lending | 35729 (33999 to 37025) | 39.5 (29.7 to 44.1) | 272.2 (216.8 to 351.7) | 473.2 (437.2 to 800.1) | 0.64 (0.45 to 0.68) |
| return_lending | 35477 (33835 to 36761) | 16.5 (12.4 to 18.8) | 135.1 (101.4 to 201.4) | 294.9 (243.1 to 542.4) | 0.11 (0.09 to 0.11) |

Throughput (requests per second): 366.2 (346.8 to 377.9)

Lendings answered 403 or 409 with a body (%): 0.71 (0.48 to 0.71). A 409 is an integrity or version conflict and is counted as an error in the tables; a 403 with a body is a business rule and is counted as served.

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 355 | 17.2 | 80.2 | 448 | 686 |
| lms-arq_books-db | 357 | 15.2 | 59.6 | 106 | 150 |
| lms-arq_lendings-db | 357 | 43.3 | 186.0 | 139 | 205 |
| lms-arq_lendings-mongo | 357 | 27.9 | 136.2 | 143 | 323 |
| lms-arq_lms-authnusers | 698 | 131.7 | 685.5 | 425 | 550 |
| lms-arq_lms-books | 714 | 21.6 | 91.8 | 542 | 637 |
| lms-arq_lms-gateway | 714 | 16.2 | 67.3 | 417 | 599 |
| lms-arq_lms-lendings | 714 | 35.0 | 104.6 | 612 | 769 |
| lms-arq_lms-library-process | 714 | 0.9 | 15.7 | 376 | 418 |
| lms-arq_lms-readers | 714 | 1.1 | 14.4 | 412 | 440 |
| lms-arq_monolith | 357 | 9.8 | 63.2 | 477 | 541 |
| lms-arq_monolith-db | 357 | 4.7 | 31.1 | 61 | 85 |
| lms-arq_process-db | 357 | 0.3 | 3.5 | 58 | 59 |
| lms-arq_rabbitmq | 357 | 22.1 | 118.7 | 222 | 392 |
| lms-arq_readers-db | 357 | 0.3 | 4.5 | 61 | 61 |
| lms-arq_users-db | 357 | 1.2 | 10.5 | 61 | 70 |

Total of the mean CPU % over the services: 348.4

### arq-compare-arq-x2-reads

Raw results: `performance/results/arq-compare-arq-x2-reads/2026-12-31-7bef742/`

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

#### Hold at 1.5 × Y (120 s to 420 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 179886 (179877 to 179917) | 3.5 (3.4 to 3.5) | 323.4 (222.0 to 508.2) | 668.9 (434.6 to 1020.7) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 84649 (84229 to 84870) | 2.8 (2.8 to 2.9) | 9.0 (8.5 to 9.7) | 17.5 (16.2 to 20.4) | 0.00 (0.00 to 0.00) |
| books_by_title | 63559 (63206 to 63874) | 3.1 (3.0 to 3.1) | 9.2 (8.7 to 10.0) | 17.7 (16.4 to 21.6) | 0.00 (0.00 to 0.00) |
| login | 31810 (31669 to 31814) | 189.3 (145.5 to 274.5) | 693.4 (449.2 to 1044.7) | 1036.3 (639.2 to 1377.5) | 0.00 (0.00 to 0.00) |
| create_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |
| return_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |

Throughput (requests per second): 599.6 (599.6 to 599.7)

#### Hold at 0.2 × Y (450 s to 750 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 24000 (23996 to 24000) | 1.9 (1.9 to 2.0) | 69.8 (69.8 to 71.5) | 75.3 (75.1 to 77.0) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 11291 (11236 to 11320) | 1.7 (1.7 to 1.8) | 2.9 (2.8 to 3.1) | 5.2 (5.1 to 5.4) | 0.00 (0.00 to 0.00) |
| books_by_title | 8452 (8418 to 8500) | 1.8 (1.8 to 1.9) | 3.0 (3.0 to 3.3) | 5.7 (5.5 to 7.2) | 0.00 (0.00 to 0.00) |
| login | 4262 (4209 to 4308) | 68.0 (68.0 to 68.8) | 75.9 (75.5 to 77.3) | 84.3 (83.5 to 86.8) | 0.00 (0.00 to 0.00) |
| create_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |
| return_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |

Throughput (requests per second): 80.0 (80.0 to 80.0)

#### Whole load phase (rise, peak, fall and low)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 254815 (254805 to 254896) | 3.2 (3.2 to 3.2) | 248.6 (182.4 to 382.9) | 593.0 (392.6 to 946.7) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 119729 (119400 to 120019) | 2.6 (2.6 to 2.6) | 8.4 (8.0 to 9.0) | 16.4 (15.4 to 18.9) | 0.00 (0.00 to 0.00) |
| books_by_title | 90087 (89702 to 90372) | 2.8 (2.8 to 2.8) | 8.6 (8.3 to 9.3) | 16.7 (15.8 to 19.5) | 0.00 (0.00 to 0.00) |
| login | 45094 (44989 to 45124) | 129.1 (114.5 to 168.8) | 619.0 (409.5 to 976.0) | 966.3 (596.7 to 1281.4) | 0.00 (0.00 to 0.00) |
| create_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |
| return_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |

Throughput (requests per second): 339.8 (339.7 to 339.9)

Lendings answered 403 or 409 with a body (%): n/a. A 409 is an integrity or version conflict and is counted as an error in the tables; a 403 with a body is a business rule and is counted as served.

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 364 | 12.1 | 35.1 | 100 | 158 |
| lms-arq_books-db | 365 | 9.5 | 65.4 | 73 | 77 |
| lms-arq_lendings-db | 365 | 0.3 | 3.4 | 66 | 67 |
| lms-arq_lendings-mongo | 365 | 4.5 | 52.0 | 124 | 284 |
| lms-arq_lms-authnusers | 730 | 197.7 | 596.5 | 461 | 520 |
| lms-arq_lms-books | 730 | 15.4 | 90.7 | 514 | 580 |
| lms-arq_lms-gateway | 730 | 11.7 | 69.7 | 318 | 342 |
| lms-arq_lms-lendings | 730 | 1.4 | 42.7 | 484 | 530 |
| lms-arq_lms-library-process | 730 | 0.8 | 9.6 | 379 | 403 |
| lms-arq_lms-readers | 730 | 0.8 | 17.8 | 426 | 466 |
| lms-arq_monolith | 365 | 0.5 | 5.5 | 457 | 476 |
| lms-arq_monolith-db | 365 | 0.2 | 1.8 | 44 | 44 |
| lms-arq_process-db | 365 | 0.2 | 1.4 | 58 | 58 |
| lms-arq_rabbitmq | 365 | 10.9 | 142.2 | 149 | 223 |
| lms-arq_readers-db | 365 | 0.3 | 2.1 | 61 | 62 |
| lms-arq_users-db | 365 | 1.5 | 7.0 | 67 | 70 |

Total of the mean CPU % over the services: 267.8

<!-- results:end -->

## 5. Analysis

### 5.1 Validity of the Campaigns

All seven campaigns have three complete runs, each with `run-<n>-summary.json`, `raw.json.gz`, `stats.csv` and `docker-ps.txt`, and each campaign has a `summary.md`. During every run, only the stack under test ran on the host. The ODSOFT stacks of the stand-in host (`lms-dev`, `lms-staging`, `lms-prod`) were removed before the first campaign, and `docker-ps.txt` records an empty stack list for `lms-p2-remote`. Earlier knee results were discarded and are not part of §4. Those runs were interrupted by a pause or by a stack removal, or their `setup()` failed ("no reader is ready") because the overloaded monolith of run 1 was not redeployed before run 2. Since commit `0491520`, `run.sh` redeploys and reseeds the stack before every run.

The knee steps were validated against generator saturation, in the same way as #61. At the knee step of every configuration, the achieved request rate matches the target (about 1.13 requests per iteration), and k6 drops no iteration. The mean CPU of k6 stays below 30%, and its peak stays below 260% of the 12 host CPUs. Dropped iterations appear only one step above the knee, together with a p95 of several seconds. This pattern shows that the system under test saturated before the generator. The peak campaigns drop iterations during the 1.5 × Y hold for the same reason: the system under test answers slowly and the VU pool runs out. k6 itself uses at most 80% CPU in these campaigns.

### 5.2 Knees and Y

| Configuration | Knee per run (it/s) | Median | Limit that fails first | Latency-only knee (p95 > 500 ms) |
|---|---|---|---|---|
| `mono-x1` | 400, 400, 400 | **400 = Y** | errors: 409 on `POST /api/lendings` (1.69–1.76%); p95 77–78 ms | 600 |
| `mono-x2` | 400, 400, 400 | 400 | errors: 409 on lendings (1.87–2.06%); p95 78–79 ms | 600 |
| `arq-x2` | 500, 500, 500 | 500 | latency: p95 1.9–5.0 s; errors ≤ 0.14% | 500 |

The monolith reaches its knee because of the error limit, not because of latency. The 409 answers come from concurrent lendings that the monolith does not serialize (assessment §2.2, B5). A second monolith replica increases these conflicts and does not move the knee. `lms-arq` keeps the lending conflicts near zero (≤ 0.14%), because lms-lendings takes a row lock on the reader. Its knee is a latency knee. An earlier, discarded `mono-x1-knee` campaign gave 300 in two runs, with errors near the 1% limit at 300 it/s. The three valid runs give 0.59–0.72% at 300 it/s. Y therefore depends on a correctness defect that is close to the limit. This dependency is stated here and in quality-scenarios §1.2.

### 5.3 Evaluation of the Scenarios

| Scenario | Criterion | Measured | Result |
|---|---|---|---|
| QS-PERF-01 (knee) | knee `arq-x2` ≥ 1.25 × knee `mono-x1` = 500 | 500 | Met, exactly at the limit. The steps are 100 it/s apart, so the real margin is not known. |
| QS-PERF-01 (hold) | 1.5 × Y hold of `arq-x2`: p95 ≤ 500 ms, errors ≤ 1% | p95 6,948 ms (4,816–11,502), errors 7.17% (4.22–7.40) | Not met |
| QS-PERF-02 | p95 of the book reads in the 1.5 × Y hold of `arq-x2` ≤ 1.25 × the p95 of `arq-x2-reads` | `book_by_isbn` 69.9 ms against 9.0 ms; `books_by_title` 70.0 ms against 9.2 ms | Not met |

At 1.5 × Y, the hold of `arq-x2` fails because of `login`: p95 18.2 s and 53% errors. Every other path stays within the limits: book reads p95 70 ms, `create_lending` p95 316 ms with 0.83% errors, and `return_lending` p95 168 ms. lms-authnusers uses the most CPU of the stack (mean 132% and peak 686% per container), so password hashing on login is the bottleneck of `lms-arq`. The monolith fails differently. In `mono-x1`, every path has a p95 of about 2.2 s, and `create_lending` has 24% errors. `mono-x2` has a similar p95 of 2.1 s and 39% lending errors. For the request rate the user perceives, `lms-arq` is therefore better on the catalogue and lending paths: p95 70 ms against 2.2 s. It is worse on login, which the monolith serves with p95 2.3 s and no errors.

### 5.4 Points of the Analysis

| Point | Finding |
|---|---|
| Gateway hop | At 0.2 × Y, the p50 of `book_by_isbn` is 2.2 ms on `arq-x2`. The p50 over all paths is 2.8 ms on `arq-x2` and 1.4 ms on `mono-x2`. The hop through lms-gateway and its filters adds about 1 ms at p50 and does not change p95 (72.9 against 72.0 ms; `login` sets the p95 in both). |
| Replicas | `mono-x2` does not raise the knee over `mono-x1` (400 for both). At 1.5 × Y it lowers the p50 from 1.45 s to 0.21 s, but the p95 stays at about 2.1 s, and the lending errors grow from 24% to 39%. Both replicas share the host CPUs and one PostgreSQL. |
| Data ownership | The book reads of `arq-x2` keep a p95 of 70 ms while `login` saturates. The monolith, with one shared pool and schema, has a p95 of 2.2 s on the same reads. Isolation is therefore partial: the reads are not blocked, but they lose about 60 ms of p95 against `arq-x2-reads` (QS-PERF-02 not met). The cause is CPU contention on the shared host with lms-authnusers, not database contention. |
| Broker | Over the whole run, RabbitMQ uses a mean of 22% CPU and lms-library-process uses 1%. The event path uses a small part of the CPU, and the CPU that the request paths lose goes to lms-authnusers. |
| CQRS | The workload does not call the lending reports of the MongoDB read model. The projector still writes the read model (`lendings-mongo` mean 28% CPU). No gain is attributed to CQRS. |
| Overhead | Means over the whole run, multiplied by the number of replicas. `arq-x2`: about 540% CPU and 6.9 GiB memory in 21 containers. `mono-x2`: about 550% CPU and 1.4 GiB memory in 3 containers. At the same offered load, the CPU is similar. `lms-arq` needs about 5 times the memory, which is against parsimonious hardware (add.md R5). The table line "Total of the mean CPU %" in §4 adds one mean per service and does not count replicas. |

The comparison shows a gain on throughput at the latency limit (knee +25%) and on the catalogue and lending paths under peak load. It shows a regression on login under peak load and on memory. The next step for QS-PERF-01 is to scale lms-authnusers or to lower the cost of the password hash. This step is not part of #45.

## 6. Limits

- k6 and all containers share one host. Additional instances compete for the same cores. The results are comparable only with each other, not as absolute capacity.
- `arq-x2` runs 21 containers and `mono-x2` runs 3. The comparison is between the two architectures as deployed on one host, not between equal resource budgets.
- The data sets are equal for the catalogue and the k6 readers. The monolith has no book copies and no seeded lendings; `lms-arq` has 2 copies per book and 2,000 seeded lendings. The lending rules of the two systems therefore differ (copy availability in `lms-arq` only).
- Three runs per configuration give a limited view of variance.
- The resource tables give means over the whole run, not over the 0.2 × Y hold. The overhead comparison therefore uses whole-run means.
- The knee steps are 100 iterations per second apart above 300, so a knee is known only to that resolution.
- The Y-relative profile drives every configuration with the same offered load. Above the knee, k6 drops iterations, so the request counts of the hold tables are achieved counts, not offered counts.
- The workload does not call the process API (sagas) or the reports of the read model. Their cost is not part of this comparison.
