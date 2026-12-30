# Service continuity during updates and partial failures

Rubric item: ODSOFT NFR 7. Supports 3.7 and 4.1. Protocol: `docs/odsoft/protocol/README.md` (version 1.1), scenarios ES-CONT-01, ES-CONT-02 and ES-CONT-03.

Status: method and tooling fixed and checked with synthetic data. The campaigns on the stand-in host are pending. Every result cell below marked "pending" is filled from `performance/results/continuity-*/*/summary.md`, which is generated from the raw data.

## 1. Question

Does a supplied service stay available while it is updated, while one of its instances fails, and while a failing release is deployed and rolled back automatically?

## 2. Scenarios and acceptance criteria

| ID | Injection (one instance of one service) | Environment | Acceptance criterion |
|---|---|---|---|
| ES-CONT-01 | Rolling update: `docker service update --detach --force <stack>_<service>` | staging | Errors ≤ 1%; no gap > 5 s without a successful response |
| ES-CONT-02 | One instance killed: `docker kill <container>` of one healthy task | staging | Errors ≤ 1%; no gap > 5 s; full healthy instance count reached ≤ 60 s after the kill |
| ES-CONT-03 | Failing release: the image built from `docs/odsoft/ci/demo/ci-fail-health.patch` with `LMS_ENVIRONMENT=prod` (`ROLLBACK_IMAGE`), or, without that image, `docker service update --health-cmd 'exit 1'` | prod | Swarm starts the rollback after 3 failed health checks; the previous specification serves requests again (`rollback_completed`, image restored). Errors and gaps are recorded, not judged |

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

## 4. Results

| Campaign | Runs | Errors (%) median [min, max] | Longest gap (s) median [min, max] | Recovery (s) median [min, max] | Rollback | Verdict |
|---|---|---|---|---|---|---|
| ES-CONT-01 books | pending | pending | pending | pending | – | pending |
| ES-CONT-02 books | pending | pending | pending | pending | – | pending |
| ES-CONT-03 books | pending | pending | pending | pending | pending | pending |

## 5. Interpretation (story 4)

Pending the results. The interpretation addresses at least the following points.

- Expected source of errors in ES-CONT-02: requests in flight on the killed instance, and requests that the routing mesh sends to the killed instance before Swarm removes it from the load balancer. Swarm does not drain connections on `docker kill`.
- Expected behaviour of ES-CONT-01: `start-first` keeps the old instance until the new one is healthy, so the healthy count does not fall below the replica count. Errors can still occur when the old task stops with open connections.
- Failures that the measurement does not detect: functional defects with a healthy process and correct status codes, failures after the monitor window, latency degradation that stays below the error definition (latency is recorded but not judged here), and failures of the database or the broker.
- Limits: one stand-in host runs the services, the load generator and the orchestrator, so the load generator competes for CPU with the services; the watcher resolution is 1 s; 3 runs give a range, not a confidence interval.
