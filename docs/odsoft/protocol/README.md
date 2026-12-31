# Measurement protocol

Version 1.1, defined by group 1 for P2 (ODSOFT). This protocol is fixed before the first campaign. Campaigns of issues #61 and #62 follow it. The ARQSOFT load comparison (#45) reuses its scripts, seed and procedure.

## 1. Scope

The protocol applies to the supplied services in the staging environment of the stand-in host:

| Item | Value | Source |
|---|---|---|
| Services | lms-books, lms-authnusers | `infra/stack/lms.yml` |
| Instances per service | 2 | `infra/stack/env/staging.env` (`APP_REPLICAS=2`) |
| Published ports | lms-books 9081, lms-authnusers 9082 | `infra/stack/env/staging.env` |
| Update policy | `start-first`, `parallelism: 1`, `monitor: 30s` | `infra/stack/lms.yml` |
| Health check | `/actuator/health`, every 10 s, 3 retries | `infra/stack/lms.yml` |

## 2. Service A and service B

Service A is **lms-books**. It is deployed to production automatically after the staging checks (rubric item 3.1). Service B is **lms-authnusers**. It is deployed to production only after a notification and a manual approval (rubric item 3.2). The approval gate is placed on the authentication service because a faulty release of that service prevents every user from signing in, whereas a faulty release of lms-books affects only the catalogue.

The project statement and the rubric label the two services differently. This protocol follows the rubric.

## 3. Definitions

| Term | Definition |
|---|---|
| Campaign | A named experiment with one workload, one load profile and one acceptance criterion, run 3 times. |
| Run | One measured k6 execution inside a campaign. |
| Capacity knee | The lowest constant arrival rate at which p95 latency exceeds 500 ms or the error rate exceeds 1%. |
| Y | The capacity knee of the supplied services in staging, in requests per second. |
| High demand | An arrival rate above Y. |
| Normal load | A constant arrival rate of 0.5 × Y. |
| Error | A response with status ≥ 400 or a transport failure (k6 `http_req_failed`). |
| Gap | The time between two consecutive successful responses. |

The thresholds of 500 ms (p95) and 1% (errors) are the same as those used by ARQSOFT, so that "high demand" has one meaning in both courses. A p95 of 500 ms is a common upper bound for interactive read requests. An error budget of 1% separates isolated faults from a saturated service.

## 4. Workloads

| Workload | Script | Requests | Mix |
|---|---|---|---|
| books | `performance/load/books.js` | `GET /api/books/{isbn}`, `GET /api/books?title=` | 80% / 20%, uniform over the 1,000 seeded books |
| login | `performance/load/login.js` | `POST /api/public/login` | uniform over the 500 seeded readers |

The read paths of lms-books are the most frequent requests of the library. Login is the entry point of every session and the most CPU-intensive request of lms-authnusers (password hashing). The books workload authenticates once in `setup()` with the bootstrap reader; the login request of setup is tagged `phase:setup` and is excluded from the metrics.

## 5. Load profiles

All profiles use the k6 arrival-rate executors, so that the offered load does not depend on the response time (open model).

| Profile | Name in scripts | Shape | Purpose |
|---|---|---|---|
| (a) Step | `step` | Start at `STEP_START` req/s, add `STEP_INCREMENT` req/s every step, hold each step for `STEP_HOLD` (default 10 steps of 10 req/s, 1 min each) | Find Y |
| (b) Peak | `peak` | From 0.2 × Y rise to 1.5 × Y in 2 min, hold 5 min, fall to 0.2 × Y, hold 5 min | ES-LOAD-01, ES-SCALE-01, ES-SCALE-02 |
| (c) Normal | `normal` | Constant 0.5 × Y for `DURATION` (default 5 min) | ES-CONT-01, ES-CONT-02, ES-CONT-03 |
| Warm-up | `warmup` | Constant `WARMUP_RATE` req/s (default 10) for 1 min | Not counted |

Y is found with the step profile on each workload. The value for each workload is the first step whose p95 exceeds 500 ms or whose error rate exceeds 1%, taken as the median over 3 runs. The value of Y is recorded in section 10 after the first measurement. Peak values above Y are expected to be rare; 1.5 × Y represents such a peak.

## 6. Evaluation scenarios and acceptance criteria

| ID | Campaign | Profile | Acceptance criterion |
|---|---|---|---|
| ES-LOAD-01 | Peak profile in staging (#61) | peak | p95 ≤ 500 ms and errors ≤ 1% for every interval at or below Y; results above Y are recorded |
| ES-SCALE-01 | Scale up during the rise (#61) | peak | The scaling script adds instances when p95 > 500 ms for 1 min; a new measurement shows the effect |
| ES-SCALE-02 | Scale down during the fall (#61) | peak | The scaling script removes instances after 3 min below 0.5 × Y, never below 2; CPU and memory drop |
| ES-CONT-01 | Rolling update under normal load (#62) | normal | Errors ≤ 1%; no gap > 5 s |
| ES-CONT-02 | One instance killed under normal load (#62) | normal | Errors ≤ 1%; no gap > 5 s; full healthy instance count reached in ≤ 60 s |
| ES-CONT-03 | Failing release in production (#54, #62) | normal | Automatic rollback starts after 3 failed health checks; the previous version serves requests again |
| ES-COMPAT-01 | Contract break (#50, done) | none | The pipeline stops before image publication |

Reasons for the numbers:

- 1 min above 500 ms before scale-up filters short spikes but reacts within the 2 min rise of the peak profile.
- 3 min below 0.5 × Y before scale-down avoids oscillation during the 5 min hold.
- A minimum of 2 instances keeps one instance available during a rolling update or a failure.
- 5 s without a successful response is the longest interruption that a user perceives as a retry rather than an outage.
- 60 s to recover covers the Swarm restart delay (5 s), the application start and two health-check intervals (10 s each).
- 3 failed health checks match the `retries: 3` value of the stack health check.

Partial failures: the scope is one instance of one application service. The duration is the time until the orchestrator replaces the instance, at most 60 s. Database and broker failures are out of scope.

## 7. Test data

`performance/load/seed.js` creates the data set through the public APIs of the services, so that the data pass the same validation as production data:

| Entity | Count | Service | Note |
|---|---|---|---|
| Authors | 200 | lms-books | `Seed Author 1` … `Seed Author 200` |
| Books | 1,000 | lms-books | ISBN-13 `978100000001x` … with a valid check digit, title `Seed Book 0001` … |
| Genres | 5 | lms-books | The genres of the `bootstrap` profile |
| Readers | 500 | lms-authnusers | `seed.readerNNN@example.org`, role `READER` |

The seed is idempotent: it ends without changes when the last seeded book already exists. Every campaign starts from the same data set. To restore the exact initial state, the staging stack and its volumes are removed and the stack is deployed again before the seed.

The seed password of the readers is generated with `openssl rand` on the first run and stored in the git-ignored file `performance/.seed.env`.

## 8. Procedure

```mermaid
flowchart LR
  D[Deploy commit under test<br/>infra/ci/deploy.sh staging SHA] --> S[Seed<br/>seed.js]
  S --> W[Warm-up 1 min<br/>not counted]
  W --> R1[Run 1] --> R2[Run 2] --> R3[Run 3]
  R1 & R2 & R3 -.-> C[docker stats every 5 s<br/>instance counts before/after]
  R3 --> M[summarize.sh<br/>median, min, max]
```

1. Take the `stand-in-host` lock. Only one campaign or deploy runs on the stand-in host at a time. The lms-arq, lms-mono and ODSOFT stacks do not run at the same time.
2. Deploy the commit under test: `infra/ci/deploy.sh staging <sha>`.
3. Run the campaign: `Y=<y> performance/run-campaign.sh <campaign> <workload> <profile> <sha>`. The script seeds, warms up for 1 min and executes 3 measured runs.
4. During each run, `docker stats` is sampled every 5 s for every container of the stack. The instance count of every service is recorded before and after each run.
5. In the scaling campaign, `SCALE_SERVICE=<service>` starts `infra/ci/scale.sh <env> <service>` next to each run (section 8.1).
6. `performance/summarize.sh` reports the median, minimum and maximum over the 3 runs of p50, p95, p99, throughput and error rate.
7. `performance/report.sh > docs/odsoft/load/tables.md` generates the result tables from the raw results.
8. Release the lock.

Campaign names: `Y-STEP-books` and `Y-STEP-login` (step profile, value of Y), `ES-LOAD-01` (peak profile, fixed 2 instances) and `ES-SCALE-01` (peak profile with the scaling script). One `ES-SCALE-01` run covers the rise and the fall of the peak profile, so it gives the evidence of ES-SCALE-01 and ES-SCALE-02.

The Jenkins pipeline `performance/Jenkinsfile` (job `load-campaign`) runs the same command under `lock('stand-in-host')`.

### 8.1 Scaling script

`infra/ci/scale.sh <env> <service> <k6-json> [log]` evaluates the k6 raw output every 10 s:

| Input | Value |
|---|---|
| Window | The last 60 s of `phase:load` points |
| p95 | 95th percentile of `http_req_duration` in the window |
| Rate | Number of `http_reqs` in the window divided by 60 s |
| Current instances | `docker service inspect` of `<stack>_<service>` |

| Rule | Action |
|---|---|
| p95 > 500 ms in every evaluation for 60 s, instances < 4 | Add 1 instance |
| Rate < 0.5 × Y in every evaluation for 180 s, instances > 2 | Remove 1 instance |
| Otherwise | Keep |

After each change both timers restart, so the next change needs a new full period. This limits oscillation. Every evaluation is logged with time, p95, rate and decision in `run-N-scale.log`. The maximum of 4 instances keeps the single stand-in host below memory exhaustion. `infra/ci/scale-test.sh` checks the rules with synthetic k6 output and a fake `docker` command.

The k6 image is pinned by version and digest: `grafana/k6:0.54.0@sha256:1f40432b1cbe7234e977f96c362c9bc550a2d2b583d014dd8669fe40d3e9e755`. The runner copies the scripts into the k6 container with `docker cp`, so it works with a local or a remote `DOCKER_HOST`. The container uses the host network and reaches the published ports on `localhost`.

### 8.2 Continuity campaigns

ES-CONT-01, ES-CONT-02 and ES-CONT-03 run with `Y=<y> performance/resilience/continuity/continuity.sh <update|kill|rollback> <workload> <sha>` (Jenkins job `continuity-campaign`, `performance/resilience/continuity/Jenkinsfile`, under the same lock). The script uses the seed, the warm-up and the normal profile of this protocol, injects the failure 60 s after the start of each run and writes its raw results to `performance/results/continuity-ES-CONT-0<n>-<workload>/`. Method and results: `docs/odsoft/continuity/README.md`.

## 9. Raw results

Each campaign writes to `performance/results/<campaign>/<YYYY-MM-DD>-<short-sha>/`:

| File | Content |
|---|---|
| `command.txt` | Date, exact command, repository commit, deployed commit, k6 image, service images with digests, k6 exit codes |
| `seed.log`, `warmup.log` | Output of the seed and the warm-up |
| `run-N.log` | k6 console output of run N |
| `run-N-summary.json` | k6 summary export of run N |
| `run-N-raw.json.gz` | k6 raw data points of run N |
| `run-N-stats.csv` | `docker stats` samples of run N |
| `run-N-scale.log` | Decisions of the scaling script in run N (scaling campaign only) |
| `instances.txt` | Instance count of every service before and after each run |
| `summary.md` | Median, minimum and maximum over the runs |

Every number in a campaign report refers to one of these directories.

## 10. Measured value of Y

| Workload | Y (req/s) | Raw results |
|---|---|---|
| books | Not reached below the generator limit L = 6,000 req/s | `performance/results/Y-STEP-books/2026-12-29-860f175-2-steps-1000-10000` (with the lower ranges `-0-steps-10-100` and `-1-steps-100-1000`) |
| login | 140 (140, 140, 140) | `performance/results/Y-STEP-login/2026-12-30-ed12566` (lms-authnusers ed12566; an earlier campaign on 30af662 gave 140, 120, 80 with runs 2 and 3 disturbed: `…/2026-12-30-30af662-1-bootstrap-steps-20-200`) |

Books: no step up to the generator limit exceeded p95 500 ms or 1% errors. Every load response had status 200 with a body of about 540 bytes, and the CPU of each lms-books task rose from about 80% to about 230%, so the requests reached the service. From the step of 7,000 req/s on, k6 reached its 1,000 virtual users and dropped iterations (73,317, 226,869 and 167,218 per run). The limit L is the last step that k6 delivered in full in all three runs. Because the peak profile needs 1.5 × Y, the scaling campaigns use the login workload.

Login: readers registered through `/api/public/register` cannot log in on the supplied lms-authnusers, because `UserService.create` encodes the password twice (`performance/results/Y-STEP-login/2026-12-29-30af662-0-seeded-readers-401/incident.txt`). The login workload therefore uses the two bootstrap accounts. The BCrypt cost of a login does not depend on the account.

## 11. Known limits

- k6 and the services share the stand-in host. The load generator competes with the services for CPU and memory. Results are therefore compared only with each other, never as an absolute capacity.
- The Swarm has a single node. Additional instances share the same CPU and memory, so scaling shows the effect of more instances, not of more hardware.
- Three runs give a limited view of the variance. The minimum and maximum are reported next to the median for this reason.
- Lendings are not held by the supplied services, so the 2,000 lendings of the full data set are not seeded here. lms-books exposes no API to create genres, so the 5 bootstrap genres are used instead of 20.
- The books workload uses one access token for all virtual users; token validation cost is included, token issuance is not.

## 12. Origin of the targets (accepted loss)

The ODSOFT objectives require the evaluation scenarios to be elicited and refined with the Product Owner (`Elicit and refine evaluation scenarios with the PO for the provided system`, C1 objectives). No elicitation session took place. Every scenario and every target of this protocol was defined by the author from the project statement, the stack configuration and common practice, and is not an agreed requirement. This gap is accepted as a loss. The table records the origin of each value, so that each value can be revised when a stakeholder target becomes available.

| Value | Used in | Origin |
|---|---|---|
| p95 ≤ 500 ms | Y, ES-LOAD-01, ES-SCALE-01 | Common upper bound for interactive read requests (section 3); the same value as `docs/arqsoft/quality-scenarios.md` §1, so that "high demand" has one meaning in both courses |
| Errors ≤ 1% | Y, ES-LOAD-01, ES-CONT-01, ES-CONT-02 | Separates isolated faults from a saturated service (section 3) |
| Y | Peak and normal profiles | Measured, not chosen (section 10) |
| 1.5 × Y, 0.5 × Y | Peak and normal profiles | Assumed peak above capacity and assumed normal load (section 5) |
| 1 min above 500 ms, 3 min below 0.5 × Y | ES-SCALE-01, ES-SCALE-02, `infra/ci/scale.sh` | Fit the 2 min rise and the 5 min hold of the peak profile (section 6) |
| 2 to 4 instances | ES-SCALE-01, ES-SCALE-02 | Availability during an update (minimum) and memory of the single stand-in host (maximum) (sections 6 and 8.1) |
| No gap > 5 s | ES-CONT-01, ES-CONT-02 | Assumed limit between a perceived retry and a perceived outage (section 6) |
| Recovery ≤ 60 s | ES-CONT-02 | Derived from the restart delay and health-check interval in `infra/stack/lms.yml` (section 6) |
| 3 failed health checks | ES-CONT-03 | Equal to `retries: 3` in `infra/stack/lms.yml` (section 6) |

Only the values derived from the configuration or from a measurement (Y, recovery time, health-check count) have an objective basis. The others (500 ms, 1%, 1.5 × Y, 5 s) are assumptions of the author. A pass or a fail against them shows the behaviour of the system relative to the assumption, not conformance with a stakeholder need.

## 13. Authorship and reuse

Author: diogo. Written by group 1 for ODSOFT P2, version 1.1 (version 1.0 with the scaling script, the campaign names and the generated tables added). The stack is a parameter (`STACK`) of the runner and of the scaling script. ARQSOFT #45 reuses `performance/load/`, `performance/run-campaign.sh`, `performance/summarize.sh` and this procedure, and cites this version.
