# Canary rollout of lms-books in prod (#56)

Author: diogo. Rubric item: ODSOFT 3.8 (individual). The group has one student, who implements both rollout strategies. The blue/green strategy of #55 is a different strategy and is documented in `blue-green.md`. Both strategies use the same Traefik router.

## 1. Individual contribution (diogo)

| Element | Location |
|---|---|
| Canary procedure | `infra/ci/canary.sh` |
| Per-version metrics from the Traefik access log | `infra/ci/canary-metrics.sh`, access log settings in `infra/stack/traefik.yml`, `log-lines` and `log-since` in `infra/ci/router.sh` |
| Per-phase k6 metrics | `infra/ci/canary-phases.sh` |
| Canary service | `lms-books-canary` in `infra/stack/lms.yml`, its image and replicas in `infra/ci/deploy.sh` |
| Router test with weights | `infra/stack/canary-router-test.sh` |
| Strategy selection in the pipeline | parameter `ROLLOUT` in `services/lms-books/Jenkinsfile` |
| Controlled failure | `docs/odsoft/ci/demo/ci-fail-canary.patch` |
| Evidence | `raw/canary/` |

The Traefik service, the routes volume, `router.sh show | apply | wait`, the `X-LMS-Route` header middlewares and `bluegreen-load.js` come from #55 and are reused without a change in behaviour.

## 2. Architecture

```mermaid
flowchart LR
  client[Clients, k6 at 0.5 x Y] -->|:8081 router books| traefik[traefik v3.6.25]
  ci[canary.sh] -->|:8083 router books-test| traefik
  ci -->|router.sh apply: weighted service books-canary-N| traefik
  ci -->|router.sh log-since: access log| traefik
  traefik -->|weight 100 - N| stable[stable service x2: live colour or lms-books]
  traefik -->|weight N| canary[lms-books-canary x1]
  stable --> db[(books-db)]
  canary --> db
```

| Element | Value |
|---|---|
| Stable service | The service named by `# live:` in the routes file: `lms-books-blue`, `lms-books-green`, or `lms-books` before the first blue/green switch. `APP_REPLICAS` (2 in prod) instances. |
| Canary service | `lms-books-canary`, the same specification as the other books services (anchor `x-books`), `CANARY_REPLICAS` instances (1). It has 0 replicas outside a canary rollout. |
| Weighted route | A Traefik file-provider service `books-canary-<N>` of type `weighted` with the stable service (weight 100 - N) and the canary (weight N). The name contains N, so `router.sh wait books books-canary-<N>@file` confirms that Traefik loaded the new weights. |
| Per-version metrics | The Traefik JSON access log (`/var/log/traefik/access.json`) keeps four fields per request: `RouterName`, `ServiceName`, `DownstreamStatus`, `Duration`. For a weighted service, `ServiceName` is the leaf service (`lms-books-canary@swarm` or the stable service). `canary-router-test.sh` checks this attribution. |

The routes file keeps the `# live:` line on the stable service during the whole rollout. A later blue/green deploy therefore finds the correct live colour.

## 3. Procedure

`infra/ci/canary.sh <env> <sha> [out-dir]` runs in the prod stage of the lms-books pipeline when the build parameter `ROLLOUT` is `canary`. The default value `bluegreen` keeps the blue/green procedure of #55.

```mermaid
sequenceDiagram
  participant S as canary.sh
  participant D as deploy.sh
  participant T as Traefik
  participant St as stable x2
  participant C as lms-books-canary x1
  S->>T: read routes: stable = "# live:" service
  S->>D: DEPLOY_SERVICE=lms-books-canary, CANARY_REPLICAS=1
  D->>C: new digest (other services keep their images)
  S->>T: route live -> stable 100%, test -> canary
  S->>C: wait for UP on :8083, smoke.sh --read-only on :8083
  loop N in 10, 50, 100
    S->>T: books -> books-canary-N (stable 100-N, canary N)
    S->>S: wait CANARY_STEP_SECONDS, read the access log of the step
    alt canary: requests < min, errors > 1 % or p95 > 500 ms
      S->>T: route live -> stable 100% (rollback to 0%)
      S->>C: scale to 0, rollback.txt, exit 1
    end
  end
  S->>St: docker service update --image <canary digest> (rolling, start-first)
  S->>T: route live -> stable 100%
  S->>C: scale to 0
```

| Step | Check | Failure reaction |
|---|---|---|
| Deploy canary | `deploy.sh`: digest resolved, Swarm rolling update, instances converged | Canary scaled to 0. It received no live traffic. |
| Canary pre-check (no user traffic) | `/actuator/health` UP and `smoke.sh --read-only` through the test route | Same as above |
| Step N % (10, 50, 100) | Requests of the `books` router to `lms-books-canary@swarm` in the step window: at least `CANARY_MIN_REQUESTS`, server error rate (status ≥ 500 or no status) ≤ 1 %, p95 ≤ 500 ms | Automatic rollback: the live route goes back to the stable service at 100 % (canary 0 %), the canary is scaled to 0, `rollback.txt` is written and the script exits 1. The pipeline then sends the failure email of #54 (`notifyProdFailure`). |
| Promotion | `docker service update --image <canary digest>` on the stable service. The canary carries 100 % during the update. The update must reach the state `completed`. | Swarm rolls the stable service back (`failure_action: rollback`). The script routes the live traffic back to the stable service (rollback). |
| Return to stable | `router.sh wait books <stable>@swarm`, canary scaled to 0 | The script stops. |

The promotion copies the exact digest that the canary ran and validated. It does not resolve the registry tag again, and it updates only the stable service. `live.txt` names the stable service, so the prod smoke stage checks the published digest on it (`digest-check.sh`).

## 4. Measurement

Two independent measurements are recorded.

| Measurement | Source | Scope | Output |
|---|---|---|---|
| Per version, per step | Traefik access log of the `books` router in the step window | Stable and canary separately: requests, server errors, error %, p95 | `step-<N>.txt` |
| Per phase, client side | k6 container on the live route at `CANARY_TRAFFIC_RATE` for the whole rollout (`K6_OUT=csv`) | All live requests: requests, failed requests, statuses | `traffic-phases.txt`, `traffic-summary.json`, `traffic-requests.csv.gz` |

The phases start at the `phase` events in `events.txt`: `before` (until step 10 %), `step-10`, `step-50`, `step-100`, `promotion` or `rollback`, `after` (`CANARY_AFTER_SECONDS` after the return to the stable service). The rows `before*`, `during*` and `after*` group the steps, the promotion and the rollback as "during".

Load: 0.5 × Y. Y is 120 req/s (provisional capacity knee of the login scenario; the method is in `docs/odsoft/load/README.md`), so the background traffic is 60 req/s of `GET /api/books/{isbn}`. When the final Y of `docs/odsoft/load/README.md` differs, the evaluation run uses `CANARY_TRAFFIC_RATE` = 0.5 × that value. Without background traffic, each step sends `CANARY_STEP_RATE` req/s through the live route for the step duration and stores the k6 summary in `k6-step-<N>.json`.

## 5. Controlled failure

`docs/odsoft/ci/demo/ci-fail-canary.patch` adds a servlet filter to lms-books. The filter answers 500 to requests with `X-LMS-Route: live`. Traefik adds this header on the live router only. The faulty version therefore passes the pre-check through the test route and receives 10 % of the live traffic. The validation of step 10 % detects the errors and the script rolls back to 0 %. This models a fault that appears only under production traffic, and it shows that the exposure is limited to the canary share for one step duration.

## 6. Evidence

Local evidence: Docker Desktop, one-node Swarm, local registry, `APP_REPLICAS=2`, `CANARY_REPLICAS=1`, 60 req/s background traffic (0.5 × Y), 30 s steps, 20 s after period. `v1` and `v2` differ only in the `revision` label; `v3fail` contains the demo patch. The images were built from this branch. The local stack ran for 14 minutes.

| Run | Directory | Result |
|---|---|---|
| Router test (whoami backends, 400 requests per weight) | `local/canary-router-test.txt` | 40, 200 and 400 responses from the canary at 10 %, 50 % and 100 %. The access log attributes the same counts to `lms-books-canary@swarm`. |
| Initial deploy v1 | `local/deploy-v1-initial.log` | `lms-books` x2 behind Traefik, `lms-books-canary` x0 |
| Full promotion v2, stable `lms-books` | `local/v2/` | See table below. `lms-books` runs the v2 digest, canary at 0 replicas. |
| Blue/green regression v1 (#55 script on the extended stack) | `local/bluegreen-v1/` | Switch `lms-books` → `lms-books-blue` passed. before 2716 / 0 errors, during 1018 / 0, after 1217 / 0. |
| Controlled failure v3fail, stable `lms-books-blue` | `local/v3fail/` | Step 10 % failed, rollback to 0 %. See table below. |

Canary steps measured from the Traefik access log (`step-<N>.txt`):

| Run | Step | Stable requests / errors / p95 | Canary requests / errors / p95 | Decision |
|---|---|---|---|---|
| v2 | 10 % | 1631 / 0 / 3.5 ms | 181 / 0 / 10.6 ms | pass |
| v2 | 50 % | 906 / 0 / 3.5 ms | 907 / 0 / 6.2 ms | pass |
| v2 | 100 % | 0 | 1811 / 0 / 4.1 ms | pass, promotion |
| v3fail | 10 % | 1633 / 0 / 4.4 ms | 182 / 182 / 7.0 ms | fail, rollback to 0 % |

Live traffic measured by k6 at 60 req/s (`traffic-phases.txt`):

| Run | before | during | after |
|---|---|---|---|
| v2 | 1729 requests, 282 errors (16.31 %) | 10439 requests, 0 errors | 1225 requests, 0 errors |
| v3fail | 3155 requests, 2 errors (0.06 %) | 3840 requests, 199 errors (5.18 %): 180 in step 10 %, 19 in the 4 s rollback | 1234 requests, 0 errors |

In `v3fail`, the faulty version answered 199 of the 7029 live requests of the rollout (2.8 %). With blue/green, the same fault reaches 100 % of the live traffic until the switch-back (`blue-green.md` §5).

The errors before step 10 % (`v2`: 278 timeouts and 4 × 500; `v3fail`: 2 × 500) occur during `docker stack deploy` of the canary. They are a local artefact, the same one that `blue-green.md` §5 describes: Docker Hub was not reachable from the workstation, so `docker stack deploy` could not pin the digests of `postgres:16-alpine` and `rabbitmq:3-management-alpine` and restarted `books-db` and `rabbitmq`. The `books-db` task history shows this restart. A host with registry access does not restart these services.

### Stand-in host and Jenkins

Prod on the stand-in host, `APP_REPLICAS=2`, `CANARY_REPLICAS=1`, builds of `lms-books-ci/main` with `ROLLOUT=canary`, `ROLLOUT_TRAFFIC_RATE=70` (0.5 × the final login Y of 140 req/s; the books workload has no knee below 6,000 req/s, see `blue-green.md` §5) and `CANARY_STEP_SECONDS=30`. Directories under `raw/canary/stand-in/`.

Full promotion, lms-books #83 (`0deea91`, `lms-books@sha256:c8164f73…`), stable `lms-books-green`:

| Step | Stable requests / errors / p95 | Canary requests / errors / p95 | Decision |
|---|---|---|---|
| 10 % | 1,940 / 0 / 3.8 ms | 216 / 0 / 12.7 ms | pass |
| 50 % | 1,077 / 0 / 3.9 ms | 1,077 / 0 / 7.0 ms | pass |
| 100 % | 0 | 2,162 / 0 / 6.1 ms | pass, promotion |

k6 at 70 req/s on the live route: before 2,586 / 0 errors, step-10 2,520 / 0, step-50 2,450 / 0, step-100 2,240 / 0, promotion 6,228 / 0, after 2,121 / 0. The promotion (rolling update of `lms-books-green` to the canary digest) took 58 s. After the run, `lms-books-green` runs `sha256:c8164f73…` with 2 replicas and the canary has 0 (`versions-after.txt`).

Controlled failure, lms-books #85 (`e930ee9`, demo patch), stable `lms-books-green`:

| Step | Stable requests / errors / p95 | Canary requests / errors / p95 | Decision |
|---|---|---|---|
| 10 % | 1,945 / 0 / 6.4 ms | 216 / 216 / 11.1 ms | fail, rollback to 0 % |

| Phase | Requests | Errors |
|---|---|---|
| before | 3,272 | 8 (0.24 %) |
| step-10 | 2,241 | 224 (10.0 %) |
| rollback | 2,519 | 22 (0.87 %) |
| after | 2,120 | 0 |

The rollback started at 06:10:47 and the live route served only the stable service at 06:10:52. The 8 errors counted in "before" occur at 06:10:14, 1 s before the `phase step-10` event: the route changed before the script logged the event, so they belong to step 10. The faulty version answered 254 of the 10,152 live requests of the run (2.5 %), between 06:10:14 and 06:10:50 (36 s, one step of 30 s plus the measurement and the rollback). `rollback.txt` names `lms-books-green` (`sha256:c8164f73…`); Mailpit received `Prod deploy rolled back: lms-books e930ee9…` (`failure-85/email.eml`).

Compared with blue/green (#81: 392 errors, 100 % of the live requests for about 6 s), the canary limited the fault to about 10 % of the requests but exposed it for about 6 times longer, because a step must run for its full window before it is judged.

## 7. Comparison with blue/green

| Topic | Canary (#56) | Blue/green (#55) |
|---|---|---|
| Exposure of a faulty version | Weight × step duration (10 % for one step in the demo) | 100 % of the live traffic until the switch-back |
| Extra capacity | 1 canary instance during the rollout | A second full colour (`APP_REPLICAS` instances) during deploy, validation and the stable period |
| Duration | 3 steps × `CANARY_STEP_SECONDS` plus the promotion (rolling update of the stable service) | One switch (1 s to 2 s) plus validation and the stable period |
| Validation | Real live traffic per version from the access log | Synthetic smoke test and k6 through the test and live routes |
| Rollback | One routes file change (canary 0 %) | One routes file change (switch-back) |
| Rollback after completion | Not instant: the old digest is gone after the promotion; a rollback is a new deploy | Instant during the stable period |
| Version mix | Two versions serve live users at the same time during the steps | One version serves live users, except during the switch |

## 8. Trade-offs and limits

| Topic | Effect |
|---|---|
| Statistical power | At 10 % of 60 req/s for 30 s, the canary receives about 180 requests. An error rate of 1 % is then about 2 errors, so a small fault can pass a short step. Longer steps or higher traffic give more confidence and a longer exposure. |
| Detection delay | The validation runs at the end of each step. A faulty canary serves its share for the whole step duration. |
| Promotion load | During the promotion, the single canary instance carries 100 % of the live traffic while the stable instances restart. At 0.5 × Y the local p95 stayed below 12 ms; a higher load can need more canary instances (`CANARY_REPLICAS`). |
| Schema compatibility and shared state | The canary and the stable service share `books-db`, RabbitMQ, Unleash and uploads. Schema changes must be backward compatible (expand, then contract). |
| Session stickiness | The weighted service has no sticky cookie, so one client can alternate between versions. The lms-books API is stateless (JWT), so this has no functional effect. |
| Error definition | Server errors only (status ≥ 500 or no response). A 4xx answer is a client error and does not fail a step. |
| Access log size | About 100 bytes per request inside the Traefik container (about 21 MB per hour at 60 req/s). A restart of Traefik clears it. |
| Read-only validation | The traffic uses `GET /api/books/{isbn}`; a fault in a write path is not detected. |
| Single router and node | The same limits as blue/green: one Traefik replica, `docker exec` on the manager node. |

## 9. Configuration

| Variable | Default | Meaning |
|---|---|---|
| `ROLLOUT` (pipeline parameter) | `bluegreen` | `canary` runs `canary.sh` in the prod stage |
| `ROLLOUT_TRAFFIC_RATE` (pipeline parameter) | empty | Sets `CANARY_TRAFFIC_RATE` and `BLUEGREEN_TRAFFIC_RATE` for the prod rollout |
| `CANARY_STEP_SECONDS` (pipeline parameter) | 60 | Sets `CANARY_STEP_SECONDS` for the prod rollout |
| `CANARY_STEPS` | `10 50 100` | Canary weights in percent |
| `CANARY_STEP_SECONDS` | 60 | Duration of each step (the evidence runs use 30) |
| `CANARY_REPLICAS` | 1 | Instances of `lms-books-canary` |
| `CANARY_MIN_REQUESTS` | 10 | Minimum canary requests per step |
| `CANARY_MAX_ERROR_PERCENT` | 1 | Maximum canary server error rate per step |
| `CANARY_MAX_P95_MS` | 500 | Maximum canary p95 per step |
| `CANARY_TRAFFIC_RATE` | empty | Background traffic on the live route (0.5 × Y for the evaluation) |
| `CANARY_STEP_RATE` | 10 | Step traffic when no background traffic is set |
| `CANARY_AFTER_SECONDS` | 30 | Background traffic after the return to the stable service |
| `CANARY_HEALTHY_TIMEOUT_SECONDS` | 180 | Wait for UP on the test route |
| `K6_LOCAL` | no | `yes` runs k6 on the local Docker engine instead of `DOCKER_HOST` |
