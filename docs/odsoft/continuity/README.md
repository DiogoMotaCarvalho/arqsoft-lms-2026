# Service continuity during updates and partial failures

Rubric item: ODSOFT NFR 7. Supports 3.7 and 4.1. Protocol: `docs/odsoft/protocol/README.md` (version 1.1), scenarios ES-CONT-01, ES-CONT-02 and ES-CONT-03.

Status: measured on 2026-12-30 on the stand-in host, staging, lms-books image `3dedb8b`, 3 runs per campaign. Every number below comes from `performance/results/continuity-ES-CONT-0<n>-books/2026-12-30-3dedb8b/summary.md`, which `summarize.sh` generates from the raw data.

## 1. Question

Does a supplied service stay available while it is updated, while one of its instances fails, and while a failing release is deployed and rolled back automatically?

## 2. Scenarios and acceptance criteria

| ID | Injection (one instance of one service) | Environment | Acceptance criterion |
|---|---|---|---|
| ES-CONT-01 | Rolling update: `docker service update --detach --force <stack>_<service>` | staging | Errors ≤ 1%; no gap > 5 s without a successful response |
| ES-CONT-02 | One instance killed: `docker kill <container>` of one healthy task | staging | Errors ≤ 1%; no gap > 5 s; full healthy instance count reached ≤ 60 s after the kill |
| ES-CONT-03 | Failing release: the image built from `docs/odsoft/ci/demo/ci-fail-health.patch` with `LMS_ENVIRONMENT=prod` (`ROLLBACK_IMAGE`), or, without that image, `docker service update --health-cmd 'exit 1'` | staging (see 3.5) | Swarm starts the rollback after 3 failed health checks; the previous specification serves requests again (`rollback_completed`, image restored). Errors and gaps are recorded, not judged |

Scope and duration of each failure:

- Scope: one instance (ES-CONT-02) or the instances of one service, replaced one at a time (`parallelism: 1`, `start-first`). The database, the broker, the other application service and the second instance are not touched. Database and broker failures are out of scope.
- Duration: ES-CONT-02 is bounded by the Swarm restart (`restart_policy: any`, delay 5 s) and the health check; the criterion fails when it exceeds 60 s. ES-CONT-01 and ES-CONT-03 last until the update or the rollback ends; the run of ES-CONT-03 is 7 min, because a broken task is unhealthy only after the 90 s start period and 3 checks 10 s apart, followed by the rollback of one task.

## 3. Method

```mermaid
sequenceDiagram
  participant C as continuity.sh
  participant K as k6 (normal profile, 0.5 x Y)
  participant W as watch.sh (1 s)
  participant S as Swarm
  C->>C: seed, 1 min warm-up (not counted)
  loop 3 runs
    C->>S: wait until all instances healthy
    C->>W: start (healthy count, running count, UpdateStatus.State, image)
    C->>K: start run (DURATION 5 min, 7 min for rollback)
    Note over C: INJECT_AFTER_SECONDS = 60
    C->>S: inject.sh <scenario>
    K-->>C: end, raw points (gzip)
    C->>W: stop
    C->>S: evidence.sh (task history, health logs)
  end
  C->>C: summarize.sh -> summary.md (analyze.py per run)
```

One command per campaign (story 1):

```sh
Y=<y> RUNS=3 ENV_NAME=staging performance/resilience/continuity/continuity.sh update books <sha>
Y=<y> RUNS=3 ENV_NAME=staging performance/resilience/continuity/continuity.sh kill books <sha>
Y=<y> RUNS=3 ENV_NAME=prod ROLLBACK_IMAGE=<patched image> performance/resilience/continuity/continuity.sh rollback books <sha>
```

The Jenkins job `continuity-campaign` (`performance/resilience/continuity/Jenkinsfile`) runs the same command under `lock('stand-in-host')`.

### 3.1 Load

The k6 `normal` profile of the protocol: constant arrival rate of 0.5 × Y requests per second, open model. Y is a parameter, because the value of Y of the books workload is limited by the load generator at about 1,000 virtual users in the step campaign of #61. `MAX_VUS` (default 500) raises the virtual user limit of this profile when 0.5 × Y needs it. k6 reports the iterations that it cannot start as `dropped_iterations`; the summary shows them, because a dropped iteration is not a request and cannot fail.

The books workload targets lms-books. The login workload targets lms-authnusers; it logs in with the bootstrap accounts, as described in `docs/odsoft/load/README.md`.

### 3.2 Measurements (story 2)

All values are computed by `performance/resilience/continuity/analyze.py` from the raw k6 points (`http_req_failed`, tag `phase:load`) and from the event file of the run.

| Value | Definition |
|---|---|
| Error rate | Failed requests / all requests of the run (status ≥ 400 or transport failure). |
| Errors after injection | Failed requests with a timestamp at or after the injection. |
| Longest gap | Maximum time between two consecutive successful requests of the run, with the time of its start relative to the injection. The timestamp of a k6 point is the start of the request, so a gap includes the duration of the last failed or slow requests. |
| Recovery | Time from the injection to the first moment at which the healthy instance count is again at least the replica count and no update or rollback is in progress, after a disturbance was observed. Resolution: 1 s (watcher interval). |
| Rollback | Final `UpdateStatus.State`, time of `rollback_started` and `rollback_completed` after the injection, whether the image after the run equals the image before it, and the highest `FailingStreak` in the health logs of the stopped tasks. |

The event times are taken on the campaign machine. The clock of the Docker engine that runs k6 can differ. `clock-offset.sh` records the offset between both clocks at the start of each run (from `docker info`), and the analysis adds it to the event times.

### 3.3 Raw results

`performance/results/continuity-ES-CONT-0<n>-<workload>/<date>-<sha>/`:

| File | Content |
|---|---|
| `command.txt` | Command, commits, k6 image, services and images, free disk space |
| `run-<n>-raw.json.gz` | k6 points, compacted with `performance/compact-raw.sh` |
| `run-<n>-summary.json`, `run-<n>.log` | k6 summary and console output |
| `run-<n>-events.txt` | `<epoch> <event> <value>`: clock offset, replicas, image, injection, every change of healthy count, running count, update state and image |
| `run-<n>-inject.txt` | Exact injection command and its output |
| `run-<n>-tasks.txt` | `docker service ps`, `UpdateStatus` and health logs of the stopped tasks |
| `summary.md` | Generated table, one row per run |

The campaign stops before the seed or a run when less than 15 GB are free (`MIN_FREE_GB`).

### 3.4 Checks without the stand-in host

| Check | Result |
|---|---|
| `sh -n` on every script | passed |
| `k6 inspect -e PROFILE=normal -e Y=9700 -e MAX_VUS=2000 performance/load/books.js` | constant-arrival-rate, 4,850 req/s, 5 min, 2,000 VUs |
| `performance/resilience/continuity/test-analyze.sh` (synthetic raw points and events: kill within limits, kill with an 8 s gap, kill with 71 s recovery, rolling update, rollback with and without health logs) | passed |

### 3.5 Choices of the measured campaigns

| Choice | Value | Reason |
|---|---|---|
| Workload and rate | books, `Y=140`, so 70 req/s | The step campaign did not reach a knee of the books workload below the generator limit of about 6,000 req/s, so 0.5 × Y of books is not defined. Y = 140 req/s is the knee of the login workload, the lowest measured knee of the supplied services. 70 req/s is the rate of the rollout runs of #55, so the results are comparable. The books workload is used because lms-books is the service that receives the update, the kill and the failing release; the login workload would measure lms-authnusers, which is not disturbed. |
| Authentication | Bootstrap reader in `setup()` | Readers seeded before the password fix cannot log in. No token is stored. |
| Environment of ES-CONT-03 | staging, service `lms-staging_lms-books` | In prod, lms-books runs as `lms-books-blue` behind Traefik (#55). A prod release is a blue/green switch, not a rolling update of one service, so a service-level rollback in prod would not be the prod release path, and it would disturb the live colour. Staging uses the same stack file, health check, `update_config` and `rollback_config` as the prod service, so the Swarm mechanism under test is identical. |
| Failing release | `docker service update --health-cmd 'exit 1'` | A patched image is not built for the campaign. The injection changes the service specification exactly as a broken release does: new tasks never become healthy. The Swarm rollback restores the previous specification, including the health check. |

## 4. Results

Median [min, max] over 3 runs. 21,000 requests per run in ES-CONT-01 and ES-CONT-02 (5 min), 29,401 in ES-CONT-03 (7 min). 0 to 1 dropped iterations per run.

| Campaign | Errors (%) | Failed requests after injection | Longest gap (s) | Recovery (s) | Lowest healthy | Rollback | Verdict |
|---|---|---|---|---|---|---|---|
| ES-CONT-01 update | 0 [0, 0] | 0, 0, 0 | 0.153 [0.132, 0.412] | 57.8 [53.0, 59.5] (end of the update) | 2/2 | – | pass ×3 |
| ES-CONT-02 kill | 0.01 [0, 0.01] | 2, 1, 2 | 0.052 [0.050, 0.071] | 18.6 [18.0, 19.5] | 1/2 | – | pass ×3 |
| ES-CONT-03 rollback | 0 [0, 0] | 0, 0, 0 | 0.061 [0.059, 0.067] | 120.2 [120.2, 233.2] (`rollback_completed`) | 2/2 | `rollback_completed`, image unchanged, FailingStreak 3 | pass ×3 |

ES-CONT-03 details: `rollback_started` 114.5 s, 114.8 s and 227.8 s after the injection; `rollback_completed` 5 to 6 s later. In run 3, Swarm replaced the first unhealthy task and started the rollback after the second one failed, so the rollback took one more failure cycle (about 113 s).

p95 of the load phase: ES-CONT-01 7.9, 8.4 and 80.0 ms; ES-CONT-02 5.8, 5.7 and 5.0 ms.

Acceptance:

| Criterion | ES-CONT-01 | ES-CONT-02 | ES-CONT-03 |
|---|---|---|---|
| Errors ≤ 1% | met (0%) | met (≤ 0.01%) | met (0%, recorded) |
| No gap > 5 s | met (≤ 0.41 s) | met (≤ 0.07 s) | met (≤ 0.07 s, recorded) |
| Full healthy count ≤ 60 s | not judged; update ended in ≤ 59.5 s | met (≤ 19.5 s) | not judged |
| Rollback after 3 failed checks, previous version serves | – | – | met: every failed task has `FailingStreak` 3, the state is `rollback_completed`, and the old tasks served all requests |

## 5. Interpretation

- **ES-CONT-01.** `start-first` keeps the old task until the new task is healthy, so the healthy count never fell below 2 and no request failed. The update of 2 tasks took 53 to 60 s, mainly the start-up of each new task and the 30 s monitor window. The p95 of 80 ms in run 3 shows that the start of a JVM next to the running tasks slows the responses on the shared host, but it stays far below 500 ms.
- **ES-CONT-02.** `docker kill` does not drain connections. The 1 to 2 failed requests per run are the requests in flight on the killed task or routed to it by the routing mesh before Swarm removed it. The remaining task served all other requests, so the longest gap stayed below the spacing of a few requests (70 req/s gives about 14 ms between requests). Swarm started a new task after about 5 s (restart delay) and it was healthy about 18.6 s after the kill.
- **ES-CONT-03.** The broken tasks never received traffic, because a task in the `starting` health state is not added to the routing mesh, and the old tasks stayed up (`start-first`). Swarm detected each failure after 3 consecutive failed checks: during the 90 s start period Docker checks every 5 s (start interval), and a failure counts only after the start period. The rollback time is dominated by the start period (about 115 s from injection to the first rollback). Run 3 shows that Swarm can replace a failed task once before it starts the rollback, which doubles the time; the previous version served requests during the whole interval.

Failures that these measurements do not detect:

- Functional defects with a healthy process and correct status codes; the workload checks only the status.
- Failures after the 30 s monitor window: Swarm restarts the task with the same image, without a rollback.
- Latency degradation below the error definition: latency is recorded (p95 above) but not judged here.
- Database or broker failures (out of scope), and failures of the Traefik routing used in prod.

Threats to validity:

- One stand-in host runs the services, the load generator and the orchestrator. The load generator competes with the services for CPU.
- The ARQSOFT stack `lms-arq` (15 services) ran on the outer engine during all runs, mostly idle; the `other containers` lines of each `command.txt` record it at the start and end of every run.
- The rate of 70 req/s is low compared to the capacity of lms-books. A failure at a higher rate can fail more in-flight requests; the error rate per in-flight request is expected to stay similar.
- ES-CONT-03 ran in staging with a health-command injection, not with the patched image in prod. The Swarm mechanism is the same; the blue/green release path of prod is evaluated in #55.
- The watcher resolution is 1 s; 3 runs give a range, not a confidence interval.

## 6. Critical evaluation

- **Adequacy of the evidence.** Each scenario ran three times with the same image and rate, and every acceptance criterion was met in every run (§4). The result answers the question of §1 for one service, one injection at a time, at 70 req/s.
- **Limits of the conclusions.** The rate is low compared with the capacity of lms-books (§5, threats to validity), and the error count of ES-CONT-02 depends on the requests in flight; at a higher rate more requests would fail on the killed task. The results do not cover database or broker failures, nor the Traefik routing of prod.
- **Consistency with the ARQSOFT stack.** The kill of one lms-lendings instance in `lms-arq` gave a similar result (errors at most 0.012%, recovery 16–17 s; `docs/arqsoft/add.md` §7, QS-AVAIL-01). The rolling update of `lms-arq` has no experiment (`docs/arqsoft/add.md` D6.6), so ES-CONT-01 is evidence for the supplied services only.
- **Proposed improvements, not implemented.** A graceful stop with connection draining would remove the 1–2 failed requests of ES-CONT-02. A shorter start period would reduce the rollback time of ES-CONT-03, at the risk of counting a slow start as a failure (`../health-rollback/README.md`, Trade-offs).
