# Health checks and automatic rollback

Rubric item: ODSOFT 3.7. Requirement: NFR 6 (automatic rollback).

## Failure policy

| Element | Value | Location |
|---|---|---|
| Health check | `wget /actuator/health`, body must contain `"status":"UP"` | `infra/stack/lms.yml`, `x-app-healthcheck` |
| Interval / timeout / retries | 10 s / 3 s / 3 | same |
| Start period | 90 s (failures in this period do not count) | same |
| Update | `parallelism: 1`, `order: start-first`, `failure_action: rollback`, `monitor: 30s` | `x-app-deploy.update_config` |
| Rollback | `parallelism: 1`, `order: start-first` | `x-app-deploy.rollback_config` |

A task is unhealthy after 3 consecutive failed health checks. Swarm then stops the task. A task that fails during the update or during the 30 s monitor window after its start counts as an update failure. With the default `max_failure_ratio: 0`, one such failure makes Swarm stop the update and restore the previous service specification, which includes the previous image digest. `start-first` keeps the old tasks running until each new task is healthy, so the old version serves requests during the failed attempt.

`docker service ps` shows the state of every instance (`Running`, `Starting`, `Failed ... unhealthy container`). `docker ps` shows `(healthy)` or `(unhealthy)` for each container.

## Pipeline reaction

```mermaid
flowchart LR
  D[docker stack deploy] --> R[rollout-status.sh<br/>poll UpdateStatus.State]
  R -- completed --> W[wait for instances,<br/>digest and /actuator/health checks]
  R -- "rollback_completed /<br/>rollback_paused" --> F[exit 3, rollback.txt<br/>with restored image]
  F --> E[Deploy prod FAILURE<br/>email to requestor and commit authors]
  W --> S[Smoke prod + digest check] --> P[Promote prod tag]
```

- `infra/ci/deploy.sh` records the image and `UpdateStatus.StartedAt` of each application service before the deploy. When the image changes, it calls `infra/ci/rollout-status.sh`. That script waits until `StartedAt` changes and the state is terminal. `completed` passes. `rollback_completed` and `rollback_paused` exit with code 3 and write `target/deploy/<env>/rollback.txt` (service, state, Swarm message, restored image) and `rollback-tasks.txt` (task history). Other states after the deploy timeout exit with code 1.
- The comparison of the image is necessary. Swarm can start a new update when `docker stack deploy` runs again with the same image after a rollback, and an old `rollback_completed` status must not fail a deploy that does not change the image.
- Both Jenkinsfiles have `post { failure { notifyProdFailure() } }` on `Deploy prod`. The email goes to `requestor()` and `developers()` through Mailpit, as in `docs/odsoft/delivery/README.md`. The subject is `Prod deploy rolled back: ...` when `rollback.txt` exists, otherwise `Prod deploy failed: ...`. The body contains `rollback.txt` and the console link. The `post always` block of the CI stage archives `target/deploy`, so `rollback.txt` is an artifact of the build.
- The same mechanism applies in dev and staging, because they use the same stack file. Only prod sends the email.

## The `prod` tag

`deploy.sh` deploys one service and keeps the image of the other service that runs in the stack. When the other service does not run in the stack, the script resolves a fallback tag. Before this change, the fallback was `main`. `Image publish` moves `main` before the approval of lms-authnusers, so an unapproved lms-authnusers image could reach prod. Now:

| Environment | Fallback tag | When the tag moves |
|---|---|---|
| dev, staging | `main` | `Image publish` |
| prod | `prod` (`FALLBACK_TAG=prod` in `infra/stack/env/prod.env`) | stage `Promote prod tag`, after `Smoke prod` and the digest check pass (`infra/ci/image-promote.sh`, `docker buildx imagetools create`, credential `ghcr-push`) |

A rolled-back or failed prod deploy does not move `prod`. If the `prod` tag of the other service does not exist yet, `deploy.sh` fails with `Commit tag prod not found` and the stack is not changed. A successful prod run of each pipeline creates the tag.

## Alternative considered

A custom watcher script could detect unhealthy tasks and run `docker service update --image <previous digest>`. It was rejected. Swarm already stores the previous specification and rolls back inside the manager, without a second network round trip or a separate process that can fail. The watcher would also need its own record of the previous digest.

## Trade-offs

| Parameter | Faster detection | More reliable detection | Cost |
|---|---|---|---|
| `interval` 10 s, `retries` 3 | lower values | higher values avoid a rollback on one slow response | each check is one HTTP request and one `wget` process per container |
| `start_period` 90 s | lower value | a value below the start-up time of Spring Boot counts start-up as failure | a broken image needs up to 90 s + 30 s before it is unhealthy |
| `monitor` 30 s | lower value | higher value catches failures that appear some time after start | each instance update takes at least 30 s longer; the prod update of 2 replicas takes about 1 min more |
| `start-first` | – | the old task serves requests until the new task is healthy | two tasks of one service run at the same time, which needs memory for one extra JVM |

Failures that this health check does not detect:

- Functional defects with a healthy process: wrong results, a broken endpoint, a broken contract. The smoke test and the contract tests cover a part of these. A smoke test failure in prod after a completed update does not roll back automatically.
- Failures that appear after the monitor window, for example a memory leak or a defect in a rarely used path. Swarm restarts the task (`restart_policy: any`) with the same image.
- Performance degradation: the check has a 3 s timeout, so slow responses below 3 s are healthy.
- Dependency failures that the actuator does not include. The default indicators include the database and RabbitMQ, so a failure of these makes the instance `DOWN`, also when the defect is not in the new release.
- Data changes: `SPRING_JPA_HIBERNATE_DDL_AUTO: update` changes the schema at start. A rollback restores the image but not the schema.

## Controlled failure

Demo patch: `docs/odsoft/ci/demo/ci-fail-health.patch`. It adds `DemoHealthIndicator` to lms-books, which reports `DOWN` when `LMS_ENVIRONMENT=prod`, and sets `LMS_ENVIRONMENT: ${ENV_NAME}` in `infra/stack/lms.yml`. Dev and staging stay healthy, so the build reaches `Deploy prod`. No production code contains a test hook. The revert commit removes the patch.

Expected sequence in prod: two new tasks start next to the old ones; after the start period and 3 failed checks, a new task is `Failed ... unhealthy container`; Swarm restores the previous digest; `rollout-status.sh` exits 3; `Deploy prod` fails; Mailpit receives `Prod deploy rolled back: lms-books <commit>`; `Promote prod tag` does not run.

## Evidence

| File | Content |
|---|---|
| `raw/local/rollback-test.txt` | `infra/stack/rollback-test.sh` on a local single-node Swarm (busybox, same update and rollback configuration): a healthy update ends `completed`; an unhealthy update ends `rollback_completed`, `rollout-status.sh` exits 3 and the previous specification runs again. The run contained one more step, removed afterwards: a redeploy of the same release after the rollback started a new update. This is the reason for the image comparison in `deploy.sh`. |
| `raw/jenkins/` | Stand-in host run of `ci-fail-health.patch` (section below). |

## Stand-in host run

Demo commit `55958dd` applied `ci-fail-health.patch`; revert commit `53d1cb9` removed it. The patch was corrected first (commit `a496baa`): Spring Boot 4 moved `Health` and `HealthIndicator` to `org.springframework.boot.health.contributor`. Prod ran `lms-books@sha256:dd6852f7…` (lms-books #64) before the run. During the whole run, k6 sent the books workload (`performance/load/books.js`, profile `normal`, `Y=120`, so 60 requests/s: 0.5 × Y of the login workload, because the books workload had no knee below the generator limit) to `lms-prod` from the stand-in host for 8 min. The small blue/green stack `lms-bgtest` of #55 ran on the outer Docker engine at the same time.

Run lms-books-ci/main #67 (commit `a496baa`, which contains the demo; image `lms-books@sha256:a3adfe12…`, started by the admin user):

| Time (UTC) | Event | Source |
|---|---|---|
| 02:08:36 | `Deploy prod` starts | `build.txt` |
| 02:08:43 | Swarm starts the update of `lms-prod_lms-books` (`updating`); the new task is `Starting` next to the two old tasks | `service-timeline.txt` |
| 02:10:40 (first sample) | The new task is `Failed … dockerexec: unhealthy container` after the start period and 3 failed checks; Swarm reports `rollback_started` | `service-timeline.txt`, `rollback-tasks.txt` |
| 02:10:41 | `rollback_completed`; the service spec is `lms-books@sha256:dd6852f7…` again | `service-timeline.txt` |
| 02:10:53 | `rollout-status.sh`: `update state after 110s: rollback_completed`, exit 3; `Deploy prod` fails; `Smoke prod` and `Promote prod tag` are skipped | `console-67.txt`, `rollback.txt` |
| 02:10:53 | Mailpit receives `Prod deploy rolled back: lms-books a496baa…` with `rollback.txt` and the console link | `rollback-email.eml` |

Results:

- **Rollback without a service gap.** k6: 28,802 requests at 59.96 requests/s, 100 % of the checks passed, `http_req_failed` 0 %, p95 4.82 ms, p99 6.79 ms, max 336.78 ms (`k6.log`, `k6-summary.json`, `k6-raw.csv.gz`). `start-first` kept both old tasks in service while the failing task started; the unhealthy task never received traffic.
- **Detection time.** 1 min 58 s from the start of the update (02:08:43) to `rollback_completed` (02:10:41), which matches the start period (90 s) plus 3 failed checks at 10 s and the restart of the old specification.
- **The `prod` tag did not move.** After the run, `lms-books:prod` is still `sha256:dd6852f7…` (`prod-tag-after.txt`).

`attempt-65/` holds a first attempt (lms-books #65, commit `55958dd`): Swarm rolled back in the same way and k6 again saw 0 errors in 28,802 requests, but `rollout-status.sh` could not reach the Docker host because the embedded DNS of the `lms-ci` network stopped resolving `lms-remote`, and the email had no recipient because the build was started by branch indexing and the commit author has no Jenkins account. Commits `6e55422` (static IP addresses and host entries) and `4371606` (mail to commit authors without an account) fixed both.

## Critical evaluation

- **Reproducible detection.** The same failing release was rolled back twice on the stand-in host (attempt 65 and run 67), each time with 0 errors in 28,802 requests. The continuity campaign repeated the mechanism three times in staging (`../continuity/README.md` §4, ES-CONT-03). In one of those runs Swarm replaced a failed task once before it started the rollback, which doubled the detection time to about 228 s; the previous version served requests during the whole interval.
- **False positives observed elsewhere.** In the ARQSOFT stack the same kind of health check (3 s timeout, 3 retries) failed on CPU-saturated lms-authnusers instances, and Swarm restarted instances that were slow, not broken (`docs/arqsoft/add.md` §7.2, D6.8). Under saturation, a short timeout therefore removes capacity when it is most needed. The parameters of this README are adequate for the measured load of lms-books (p95 below 10 ms in the rollback run), not for a saturated service.
- **Trade-off taken.** Fast detection was given up for reliability: a broken release needs about 2 min to be rolled back, and the `start-first` order keeps the old version in service during that time. The cost is one extra JVM per service during each update (§Trade-offs).
- **Undetected failures** are listed in §Trade-offs. The most relevant one for a release is a functional defect with a healthy process: a failed `Smoke prod` after a completed update does not roll back. A rollback triggered by the smoke test is the proposed improvement; it is not implemented.
- **Revisit when** a service runs near saturation in prod (lengthen the timeout or use a liveness check that does not call the database), or when the schema changes in a release (a rollback restores the image only).
