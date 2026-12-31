# Availability and Elasticity Experiments (lms-arq)

This document records the availability and elasticity experiments of the `lms-arq` stack (issue #46, rubric criteria ASR-AVAIL and ASR-ELAST). It states the method, the conditions and the limits of each experiment, and it gives the observations and their architectural interpretation. The quality scenarios are defined in `quality-scenarios.md` §2.2 and §2.3.

Status: measured on 2026-12-31, three runs per experiment.

## 1. Common Method

| Item | Value |
|---|---|
| Stack | `lms-arq` (`infra/stack/arqsoft.yml`) as deployed by the last campaign of #45, two instances of every application service |
| Entry point | `lms-gateway` on port 8100 |
| Load generator | `grafana/k6:0.54.0` pinned by digest (`performance/resilience/arq-avail/lib.sh`), host network, same host as the stack |
| Workload | `performance/load/arq-avail/mix.js`: 40% `GET /api/books/{isbn}`, 30% `GET /api/books?title=`, 20% `GET /api/lendings/2025/1`, 10% `POST /api/lendings` for 50 readers registered in the setup. With `LOGIN_SHARE=s`, a share s of the iterations is replaced by `POST /api/public/login` of the librarian. One iteration sends one request. |
| Success | HTTP 200 for reads and login; 201, or 403 with a business body, for lending creation; every request has a 10 s timeout |
| Y | 400 requests per second, the value of quality-scenarios §1.2 (knee of `mono-x1-knee`, #45) |
| Normal load | Constant arrival rate of 0.5 × Y = 200 requests per second (`PROFILE=normal`) |
| Peak profile | 0.2 × Y = 80 → 1.5 × Y = 600 requests per second in 2 min, hold 5 min, → 80 in 30 s, hold 5 min (`PROFILE=peak`, same stages as `performance/load/lib.js`) |
| Resource sampling | `docker stats` of every `lms-arq_` container every 5 s (`stats.csv`) |
| Results | `performance/results/<campaign>/<YYYY-MM-DD>-<short-sha>/run-<n>/`; k6 raw output kept as `raw.json.gz` only; service logs gzipped |
| Guards | Each script aborts when less than 15 GB are free, holds a lock so that only one experiment runs at a time, and stops itself at a deadline of the planned duration plus 5 min. `docker service logs` is limited to 30 s, because it can block indefinitely. |
| Host | The stand-in host (12 CPUs), under the `stand-in-host` lock; no other stack under load |

Y is used in requests per second. A #45 iteration sends about 1.15 requests, so 0.5 × Y in this mix is a slightly lower request rate than 0.5 × Y in #45. The deviation is small and keeps the system below saturation, which is the purpose of normal load (quality-scenarios §1.3).

### 1.1 Measures

`performance/resilience/arq-avail/gaps.py` reads the k6 raw output and the event log of a run. It reports:

- the error rate per path and per phase (before, outage, recovery), split by the `phase` marks of `events.log`;
- the overall error rate, and the error rate of a selected set of unrelated paths, against the 1% limit;
- the longest interval without a successful response, over all paths and over the unrelated paths, against the 5 s limit. The interval is measured between consecutive successful samples of the load phase, including the start and the end of the load.

The recovery time is the time from the fault to the moment when the configured number of instances is running with Docker health status `healthy`. The script polls once per second.

## 2. QS-AVAIL-01: Loss of One lms-lendings Instance

Script: `performance/resilience/arq-avail/kill-instance.sh`. Results: `performance/results/arq-avail-kill-lendings/2026-12-31-1b3651e/run-{1,2,3}/summary.md`.

| Phase | Duration | Action |
|---|---|---|
| Before | 60 s after the first load sample | Normal load |
| Outage | From the fault to full health | `docker kill` of one healthy `lms-lendings` container; the Swarm restart policy replaces it |
| Recovery | Until 180 s after the fault | Normal load |

| Run | Requests | Errors (all) | Errors in outage phase | Longest interval without success | Back to 2 of 2 healthy |
|---|---|---|---|---|---|
| 1 | 48,001 | 2 (0.004%) | 0 of 3,400 | 0.078 s | 17 s |
| 2 | 48,001 | 3 (0.006%) | 1 of 3,400 | 0.046 s | 16 s |
| 3 | 48,001 | 6 (0.012%) | 1 of 3,200 | 0.039 s | 16 s |

| Measure | Limit | Result | Verdict |
|---|---|---|---|
| Error rate | ≤ 1% | ≤ 0.012% | Met |
| Interval without success | ≤ 5 s | ≤ 0.078 s | Met |
| Full healthy count | ≤ 60 s | 16–17 s | Met |

The few errors are single `create_lending` and `lending_by_number` failures; most of them occur before the fault, so they are not caused by it. The gateway routes through the Swarm service address, so the requests of the killed instance move to the surviving instance without a visible interruption.

## 3. QS-AVAIL-03: lms-books Unavailable

Script: `performance/resilience/arq-avail/stop-books.sh`. Results: `performance/results/arq-avail-stop-books/2026-12-31-3decdbf/run-{1,2,3}/summary.md` with `convergence/convergence.log`. The script reuses the convergence check of #39 (`services/lms-gateway/scripts/convergence.sh`) with an outage hold of 60 s (`OUTAGE_HOLD_SECONDS`), on book `9781000000016`, which is outside the ISBNs of the load mix so that the load does not change its lent-copy count.

| Phase | Action |
|---|---|
| Before | 60 s of normal load |
| Outage | `lms-books` scaled to 0; one lending is created through the gateway; the outage is held for 60 s |
| Recovery | `lms-books` scaled back to 2; the check waits until the copy of the lent book reaches the `LENT` status, then returns the lending and waits for the copy to become available again |

Unrelated paths: `lending_by_number`, `create_lending`. Book paths are expected to fail during the outage; their error rate is reported but not judged.

| Run | Unrelated paths errors | Longest interval without success (unrelated) | Book paths errors in outage | Book paths errors in recovery | Lending while lms-books is stopped | Copy `LENT` after restart | Copy available after return | Convergence exit code |
|---|---|---|---|---|---|---|---|---|
| 1 | 0 of 28,353 (0.00%) | 0.181 s | 96.6–97.3% | 3.8–4.2% | 201 (`2026/112`) | 14 s | 1 s | 0 |
| 2 | 2 of 28,592 (0.01%) | 0.152 s | 96.8–96.9% | 3.9–4.1% | 201 (`2026/113`) | 13 s | 1 s | 0 |
| 3 | 4 of 28,716 (0.01%) | 0.239 s | 95.1–95.7% | 3.3–3.7% | 201 (`2026/114`) | 12 s | 1 s | 0 |

| Measure | Limit | Result | Verdict |
|---|---|---|---|
| Error rate of unrelated endpoints | ≤ 1% | ≤ 0.01% | Met |
| Pending saga steps complete without manual action | Yes | Exit code 0 in all runs; the copy status catches up 12–14 s after the restart | Met |
| No lost or duplicated effect | Lent-copy count returns to its initial value | 0 → 1 → 0 in all runs | Met |

The overall error rate is about 11% in every run. All of it is on the two book paths, whose owner is stopped; this is the expected degradation and not a violation of QS-AVAIL-03. The book errors of the recovery phase occur in the first seconds after the scale command, while the new lms-books instances start; the phase is marked at the command, not at the first healthy instance.

## 4. Elasticity (QS-ELAST-01, QS-ELAST-02)

Script: `performance/resilience/arq-avail/elasticity.sh`. Results: `performance/results/arq-elasticity/2026-12-31-f43cc68/run-{1,2,3}/` (`scale.log`, `replicas.csv`, `stats.csv`, `summary.md`). The script runs `infra/ci/scale.sh` of #61 unchanged, with `STACK=lms-arq`, on the live k6 output.

| Parameter | Value |
|---|---|
| Scaled service | `lms-authnusers` |
| Login share | `LOGIN_SHARE=0.25` |
| Scale up | p95 of all requests > 500 ms for 60 s, one instance at a time, at most 4 |
| Scale down | Request rate < 0.5 × Y (200 requests per second) for 180 s, one instance at a time, never below 2 |
| Decision interval | 10 s, over a 60 s window |

### 4.1 Choice of the Scaled Service and of the Login Share

#45 shows that `login` is the path that saturates `lms-arq` at 1.5 × Y: p95 18.2 s and 53% errors, with lms-authnusers using the most CPU of the stack (password hashing), while the catalogue and lending paths stay within the limits (`performance.md` §4). Scaling lms-books, as planned in phase 1, would therefore not exercise the scale-up rule. Two calibration observations confirm this:

- Three peak runs with `LOGIN_SHARE=0.15` (90 logins per second at the hold) kept the p95 of all requests at or below 144 ms; `scale.sh` made no decision (`performance/results/arq-elasticity-login15/2026-12-31-08b48c2/`, raw output removed, summaries and scale logs kept).
- Short probes of 40 s with logins only reached a p95 of 101 ms at 100 logins per second, 2.9 s at 150 and 7.0 s at 200, with two lms-authnusers instances.

`LOGIN_SHARE=0.25` gives 150 logins per second at the hold of 1.5 × Y. This is the band where the login capacity of two instances ends, and it is close to the login rate of the #45 peak (18% of about 690 requests per second, about 124 per second, plus the CPU of the lending paths of that mix). At 0.2 × Y the login rate is 20 per second, well below the capacity.

### 4.2 Results

| Run | Scale up 2 → 3 | Scale up 3 → 4 | Scale down 4 → 3 | Scale down 3 → 2 | Minimum instances | Login errors | Errors of other paths |
|---|---|---|---|---|---|---|---|
| 1 | after 70 s above 500 ms (p95 2.0 s) | after 69 s (p95 2.0 s) | after 182 s below 200 req/s | after 187 s | 2 | 51.8% | 1 of 168,233 |
| 2 | after 65 s (p95 4.3 s) | after 64 s (p95 7.4 s) | after 181 s | after 187 s | 2 | 49.6% | 0 of 161,056 |
| 3 | after 69 s (p95 2.0 s) | after 69 s (p95 10.0 s) | after 183 s | after 187 s | 2 | 49.9% | 0 of 162,581 |

The durations are measured from the start of the condition to the decision; they exceed 60 s and 180 s by at most one decision interval of 10 s.

Resources, means of the `docker stats` samples in the 60 s before the first scale-down (about 4 lms-authnusers instances, low load) and after the second scale-down (2 instances, low load):

| Run | Stack memory before → after | lms-authnusers memory before → after | Stack CPU before → after | lms-authnusers CPU before → after |
|---|---|---|---|---|
| 1 | 7,790 → 7,140 MiB | 1,482 → 882 MiB | 1,078% → 159% | 919% → 121% |
| 2 | 7,750 → 7,205 MiB | 1,464 → 943 MiB | 1,097% → 147% | 967% → 123% |
| 3 | 7,792 → 7,277 MiB | 1,464 → 973 MiB | 1,099% → 141% | 942% → 113% |

The CPU of the window before the scale-down is inflated by the restarts of lms-authnusers instances (§4.3), so the memory figures are the better evidence of resource release: about 520–650 MiB for the stack, and about 500–600 MiB for lms-authnusers.

| Measure | Limit | Result | Verdict |
|---|---|---|---|
| QS-ELAST-01: scale up when p95 > 500 ms for 1 min | Decision after ≥ 60 s above the limit | 64–70 s, in all runs, up to 4 instances | Met |
| QS-ELAST-02: scale down after 3 min below 0.5 × Y | Decision after ≥ 180 s below 200 req/s | 181–187 s, in all runs | Met |
| QS-ELAST-02: never below 2 instances | Minimum 2 | 2 | Met |
| QS-ELAST-02: host resources decrease after scale-down | Measurable decrease | Memory −520 to −650 MiB; CPU lower | Met |

### 4.3 Observation: Scaling Does Not Remove the Login Saturation

The scaling rules behave as specified, but the added instances do not restore the login path. The p95 of all requests stays at about 10 s (the request timeout) for the whole hold, and about half of the logins fail in every run. `replicas.csv` shows the cause: under CPU saturation the health check of lms-authnusers (3 s timeout, 3 retries) fails, Swarm replaces the instance, and the count of healthy instances drops to 0 several times during the hold, also after the scale-up to 4. A new instance spends its start period (JVM start, up to 120 s) competing for the same 12 CPUs. On a single host, scaling a CPU-bound service adds no capacity once the host CPU is saturated; it adds start-up cost. The other paths are unaffected (at most 1 error in about 160,000 requests), which shows that the failure stays inside the saturated service.

## 5. Interpretation

### 5.1 Failure Propagation Compared with the Monolith

The monolith experiment of #34 (`assessment.md` §3.2) stops the single database under the same normal load of 200 requests per second. Every endpoint group fails, including login, with 93–95% errors during the outage and 12–13% in the recovery phase; the errors end about 15 s after the database is back.

| Fault | Monolith (#34) | lms-arq (#46) |
|---|---|---|
| Loss of one instance | Not measured (one application instance) | No visible effect: ≤ 0.012% errors, longest interval without success 0.08 s, replacement healthy in 16–17 s |
| Loss of a data owner | Database stop: every group fails (93–95%) | lms-books stopped: only the book paths fail; lending reads and lending creation continue with ≤ 0.01% errors, from the copy replica of lms-lendings |
| Pending work after recovery | No asynchronous work | The copy status of a lending created during the outage catches up 12–14 s after the restart, through the broker, without manual action |

The decomposition with one database per service (ADR 0004), the local replicas (ADR 0005, 0006) and two instances per service (ADR 0009) turn a total outage into a partial degradation that is confined to the owner of the failed resource.

### 5.2 Infrastructure Overhead and Elasticity

Elasticity in `lms-arq` acts on one service at a time and leaves the fixed infrastructure in place: lms-gateway (2 instances), RabbitMQ, six PostgreSQL databases, MongoDB and the legacy monolith for notifications. After the scale-down the stack still uses about 7.1–7.3 GiB of memory, of which lms-authnusers uses about 0.9 GiB. The elastic part is therefore a small fraction of the footprint; the fixed part is the cost of the decomposition (`performance.md` §5.4 measures about 5 times the memory of the monolith with two replicas). The scale-down releases resources measurably, but parsimony is limited by the fixed infrastructure, not by the scaling rule.

The rule of 500 ms for 1 min reacts to the right symptom, but on a single host it cannot add CPU. A useful scale-up of lms-authnusers requires more hosts, or a cheaper password hash or a token cache; the health check also needs a longer timeout so that saturation does not turn into restarts.

## 6. Run Commands

Prerequisites: the `stand-in-host` lock; `lms-arq` deployed; no other stack under load. Each command runs one experiment; the lock rejects a second concurrent launch.

```sh
Y=400 OUT=performance/results/arq-avail-kill-lendings/<date>-<sha>/run-<n> performance/resilience/arq-avail/kill-instance.sh
Y=400 OUT=performance/results/arq-avail-stop-books/<date>-<sha>/run-<n> performance/resilience/arq-avail/stop-books.sh
Y=400 SERVICE=lms-authnusers LOGIN_SHARE=0.25 OUT=performance/results/arq-elasticity/<date>-<sha>/run-<n> performance/resilience/arq-avail/elasticity.sh
```

| Experiment | Planned duration per run | Deadline |
|---|---|---|
| Kill one lms-lendings instance | about 5 min | 600 s |
| Stop lms-books | about 9 min | 840 s |
| Elasticity | about 13 min | 1,110 s |
