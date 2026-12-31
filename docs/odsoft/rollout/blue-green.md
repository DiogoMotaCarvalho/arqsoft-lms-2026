# Blue/green rollout of lms-books in prod (#55)

Author: diogo. Rubric item: ODSOFT 3.8 (individual). The canary strategy of #56, also by diogo, is a different strategy and is documented in `canary.md`.

## 1. Architecture

Traefik is the router in front of lms-books in prod. It is the first deliverable of this issue and it is reusable by other rollout strategies.

```mermaid
flowchart LR
  client[Clients] -->|:8081 entrypoint books| traefik[traefik v3.6.25]
  ci[bluegreen.sh] -->|:8083 entrypoint books-test| traefik
  ci -->|router.sh: write /dynamic/routes.yml| traefik
  traefik -->|router books, header X-LMS-Route: live| live[lms-books-green x2]
  traefik -.->|router books-test, header X-LMS-Route: test| idle[lms-books-blue x2 or x0]
  live --> db[(books-db)]
  idle --> db
```

| Element | Value | Location |
|---|---|---|
| Router | `traefik:v3.6.25`, pinned by digest, 1 replica on a manager node, `start-first` update | `infra/stack/traefik.yml` |
| Backends | Swarm provider. Each colour has the label `traefik.http.services.lms-books-<colour>.loadbalancer.server.port=8080`. Refresh every 5 s. | `infra/stack/lms.yml` |
| Routes | File provider on the volume `traefik-dynamic`. The live colour is the file `/dynamic/routes.yml`. A restart of Traefik keeps the file. | `infra/stack/traefik.yml` |
| Route changes | `router.sh <env> show \| apply <file> \| wait <router> <service>`. `apply` writes the file atomically. `wait` reads the Traefik API until the router is enabled on the expected service. | `infra/ci/router.sh` |
| Ports in prod | 8081 live route, 8083 test route, 8091 direct port of the old `lms-books` service | `infra/stack/env/prod.env` |
| Colours | `lms-books-blue`, `lms-books-green`: the same specification as `lms-books` (anchor `x-books`), with their own image and replica count | `infra/stack/lms.yml` |

The application is not redeployed to switch the live colour. Only the routes file changes. Traefik reloads the file in about 1 s to 2 s.

## 2. Procedure

`infra/ci/bluegreen.sh <env> <sha> [out-dir]` runs in the prod stage of `services/lms-books/Jenkinsfile` (`blueGreenDeployTo('prod')`). The other environments keep the rolling update of #53.

```mermaid
sequenceDiagram
  participant S as bluegreen.sh
  participant D as deploy.sh
  participant T as Traefik
  participant L as live colour
  participant I as idle colour
  S->>T: read routes: live service, idle colour = other colour
  S->>D: DEPLOY_SERVICE=lms-books-<idle>, <idle> replicas = APP_REPLICAS
  D->>I: new digest (live colour, lms-authnusers keep their images)
  S->>T: route live -> L, test -> I
  S->>I: wait for UP on :8083, smoke.sh + k6 on :8083
  alt idle validation fails
    S->>I: scale to 0 (live route not changed), exit 1
  else idle validation passes
    S->>T: route live -> I, test -> L (switch)
    S->>I: smoke.sh + k6 on :8081
    alt post-switch validation fails
      S->>T: route live -> L (switch-back), write rollback.txt
      S->>I: scale to 0, exit 1
    else passes
      S->>S: keep L for BLUEGREEN_STABLE_SECONDS (instant switch-back target)
      S->>L: scale to 0
    end
  end
```

| Step | Check | Failure reaction |
|---|---|---|
| Deploy idle colour | `deploy.sh`: digest resolved, Swarm rolling update with `failure_action: rollback`, instances converged | Idle colour scaled to 0. The live route does not change. |
| Idle validation (no user traffic) | `/actuator/health` UP, `smoke.sh --read-only` and k6 (`BLUEGREEN_VALIDATION_RATE` req/s for `BLUEGREEN_VALIDATION_DURATION`, errors < 1 %, p95 < 500 ms) through the test route | Same as above |
| Switch | `router.sh wait books lms-books-<idle>@swarm` | The script stops. |
| Post-switch validation | The same smoke test and k6 run through the live route | Switch-back to the previous colour, `rollback.txt`, email of #54 (`notifyProdFailure`) |
| Stable period | `BLUEGREEN_STABLE_SECONDS` (default 120 s) | The previous colour still runs: a switch-back is one `router.sh apply`. |
| Scale-down | `docker service scale <previous>=0` | Hardware is used only by the live colour after the stable period. |

The first run in an environment where no colour is live (the routes file has no `# live:` line) treats the existing `lms-books` service as the live service. After the first switch, `lms-books` is scaled to 0 and is not used again.

`target/deploy/prod/live.txt` names the live colour. The prod smoke stage checks the published digest on that colour (`digest-check.sh`).

## 3. Measurement of the switch

When `BLUEGREEN_TRAFFIC_RATE` is set, a k6 container sends `GET /api/books/{isbn}` to the live route at that rate during the whole procedure. For the evaluation, the rate is 0.5 × Y (Y from `docs/odsoft/load/README.md`). `bluegreen-phases.sh` counts requests and errors per phase:

| Phase | Interval |
|---|---|
| before | from the start until `switch started` |
| during | from `switch started` until `post-switch validation passed` or `switched back` |
| after | from that event until the end of the stable period |

Outputs in the output directory: `events.txt` (epoch timestamps), `traffic-phases.txt`, `traffic-summary.json`, `traffic-requests.csv.gz`, `colours-before.txt`, `colours-after*.txt` (digest and replicas per colour), `routes-live-*.yml`, `smoke-*.txt`, `k6-*.json`.

## 4. Controlled failure

`docs/odsoft/ci/demo/ci-fail-bluegreen.patch` adds a servlet filter to lms-books. The filter answers 500 to requests that carry `X-LMS-Route: live`. Traefik adds this header on the live router only. The faulty version therefore passes the idle validation and fails only after the switch. This models a fault that appears only under production traffic. The idle-validation failure path is shown by `ci-fail-health.patch` (#54) or by a commit without an image.

## 5. Evidence

Local evidence (Docker Desktop, one-node Swarm, local registry, `APP_REPLICAS=1`, 20 req/s background traffic, 30 s stable period) is in `raw/blue-green/local/`. The images were built from this branch. `v1` and `v2` differ only in a label.

| Run | Directory | Result |
|---|---|---|
| Traefik test (whoami backends) | `local/traefik-test.txt` | Default route, route change in 2 s, routes kept after a Traefik restart |
| Initial deploy, lms-books behind Traefik | `local/deploy-v1-initial.log` | lms-books serves the live route |
| First switch lms-books → blue (v2) | `local/v2/` | Switch passed. During: 400 requests, 0 errors. The 121 errors before the switch come from the one-time restart of Traefik for a new Traefik setting. |
| Switch blue → green (v1) | `local/v1/` | before 1440 / 0 errors, during 420 / 0, after 3 / 0. Blue scaled to 0. |
| Controlled failure (demo patch) blue | `local/v3fail/` | Idle validation passed (201 requests, 0 failed). After the switch, the health check on the live route failed. The switch-back took 2 s; the live route served the faulty version for 5 s in total (`events.txt`). During: 100 requests, 43 answers 500. Live route back on green. |
| Idle failure (missing image) | `local/missing/` | The live route did not change. |

The errors before the switch in `local/v3fail/` (221 timeouts, 2 × 500) occur 8 s to 27 s after `docker stack deploy`. They are a local artefact: Docker Hub was not reachable from the workstation, so `docker stack deploy` could not pin the digests of `postgres:16-alpine` and `rabbitmq:3-management-alpine` and restarted `books-db` and `rabbitmq` at each deploy. A host with registry access does not restart these services.

### Stand-in host and Jenkins

Prod on the stand-in host, `APP_REPLICAS=2`, builds of `lms-books-ci/main` with `ROLLOUT=bluegreen` and `ROLLOUT_TRAFFIC_RATE=70`. The rate is 0.5 × Y with the final login Y of 140 req/s (`docs/odsoft/load/README.md`). The books workload has no capacity knee below 6,000 req/s, so 0.5 × its own knee is not defined; the login-based value keeps the rate of every rollout run the same. Stable period 120 s. Directories under `raw/blue-green/stand-in/`; each holds `console.txt`, `events.txt`, `traffic-phases.txt`, `traffic-summary.json`, `traffic-requests.csv.gz`, the colour, route, smoke and k6 files.

| Run | Build, commit | Switch | Traffic before / during / after (requests, errors) | Result |
|---|---|---|---|---|
| First switch | #77, `ce3c851` | `lms-books` → `lms-books-blue` | 4,447 / 0 · 2,589 / 0 · 8,417 / 0 | Passed. `lms-books` scaled to 0 after the stable period. Digest `lms-books@sha256:1e62ee1b…`. |
| Blue → green | #79, `03d8218` | `lms-books-blue` → `lms-books-green` | 5,055 / 0 · 2,520 / 0 · 8,446 / 0 | Passed. Route change in 5 s (`switch started` 05:39:05, `switched` 05:39:10), post-switch validation passed 31 s later; blue scaled to 0. Idle validation: 301 requests, p95 13.7 ms; live validation: 301 requests, p95 8.9 ms. Digest `lms-books@sha256:dd1e15d7…`. |
| Controlled failure | #81, `f6dd95f` (demo) | `lms-books-green` → `lms-books-blue` → back to green | 4,898 / 0 · 770 / 392 (50.9 %) · 28 / 0 | Idle validation passed. After the switch, the live validation failed and the script switched back: `switch started` 05:51:01, `switched` 05:51:07, `switched back` 05:51:12. The 392 responses 500 fall between 05:51:04 and 05:51:09, about 6 s. `rollback.txt` names green (`sha256:dd1e15d7…`); Mailpit received `Prod deploy rolled back: lms-books f6dd95f…` (`failure-81/email.eml`). The `prod` tag did not move. |

Every switch without a fault served the background traffic without a failed request. The fault reached 100 % of the live traffic for about 6 s, which is the cost of blue/green compared with the 10 % exposure of the canary (`canary.md` §6). The idle-failure path was not repeated on the stand-in host; lms-books #75 (`32ed7a7`) shows it by accident: its idle validation failed (k6 could not resolve the host), the live route stayed on `lms-books`, and blue was scaled to 0.

The first prod run needed three fixes, all on `main`: Traefik v3.3.4 used the Docker API 1.24, which Docker Engine 29 of the re-bootstrapped stand-in host refuses, so it was upgraded to v3.6.25 (`6480f1e`); the Traefik Swarm provider also read the `lms-books` services of `lms-staging`, so it is now limited to its own stack (same commit); and the k6 containers started by Jenkins run on the `lms-ci` network with a host entry (`ce3c851`).

## 6. Trade-offs

| Topic | Effect |
|---|---|
| Double capacity | During the deploy, the validation and the stable period, two colours run (2 × `APP_REPLICAS` lms-books instances). The scale-down after `BLUEGREEN_STABLE_SECONDS` returns to one colour. A longer stable period gives a longer instant switch-back window and costs more hardware. |
| Schema compatibility | Both colours use the same `books-db`. Hibernate `ddl-auto: update` of the new colour changes the schema while the old colour serves traffic. A schema change must be backward compatible (expand, then contract in a later release). Otherwise the switch-back can fail. |
| Shared state | Unleash flags, RabbitMQ and uploads are shared. A message sent by the new colour stays in the system after a switch-back. |
| Exposure during the failure window | Post-switch validation exposes all live users to the new version for its duration (about 3 s to 20 s). Canary (#56) limits the exposed share instead. |
| Validation depth | The smoke test and k6 use read-only requests. A fault in a write path is not detected by the automatic validation. |
| Single router | Traefik is one replica. Its restart interrupts traffic for some seconds; `start-first` reduces this for updates. |
| Single node | `router.sh` uses `docker exec` on the Traefik container, so the Docker client must reach the node that runs Traefik (a manager node). |

## 7. Configuration

| Variable | Default | Meaning |
|---|---|---|
| `BLUEGREEN_STABLE_SECONDS` | 120 | Time the previous colour runs after a successful switch |
| `BLUEGREEN_VALIDATION_RATE` | 10 | k6 rate of each validation (req/s) |
| `BLUEGREEN_VALIDATION_DURATION` | 30s | k6 duration of each validation |
| `BLUEGREEN_TRAFFIC_RATE` | empty (no traffic) | Background traffic on the live route (0.5 × Y for the evaluation) |
| `BLUEGREEN_HEALTHY_TIMEOUT_SECONDS` | 180 | Wait for UP on the test route |
| `K6_LOCAL` | no | `yes` runs k6 on the local Docker engine instead of `DOCKER_HOST` |
| `BLUE_GREEN`, `STACK_FILES`, `BOOKS_TEST_PORT`, `BOOKS_DIRECT_PORT` | see `infra/stack/env/*.env` | Blue/green mode, Traefik stack file and ports per environment |
