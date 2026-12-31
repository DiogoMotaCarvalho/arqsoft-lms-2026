# Feature flags: dark launch and kill switch (#57)

This document describes how the release of a feature is separated from its deployment in lms-books (rubric ODSOFT 4.3). The feature is `GET /api/books/{isbn}/summary`. The flag is `books.summary`. The flag service is a self-hosted Unleash with its own Postgres in each environment.

## 1. Architecture

```mermaid
flowchart LR
  client[Client with JWT] -->|GET /api/books/isbn/summary| books[lms-books x N]
  books -->|poll every 5 s, client token| unleash[unleash]
  unleash --> udb[(unleash-db Postgres)]
  flags[infra/ci/flags.sh] -->|admin API, admin token| unleash
  jenkins[lms-books pipeline] -->|flags.sh env after each deploy| flags
  probe[infra/ci/killswitch.sh + k6 probe] -->|flags.sh env off| flags
  probe -->|GET every 100 ms| books
```

| Element | Location | Role |
|---|---|---|
| `unleash` (`unleashorg/unleash-server:8.4.0`), `unleash-db` (`postgres:16-alpine`) | `infra/stack/lms.yml` | One flag service per stack (`lms-dev`, `lms-staging`, `lms-prod`) on its own overlay network `flags`. Only lms-books joins that network. |
| Unleash UI and API port | `infra/stack/env/<env>.env` (`UNLEASH_PORT`) | dev 10242, staging 9242, prod 8242. |
| Secrets | `infra/ci/stack-secrets.sh` | Swarm secrets `lms-<env>-unleash-db-password`, `lms-<env>-unleash-admin-token`, `lms-<env>-unleash-client-token`. The Unleash container reads them at start (`INIT_ADMIN_API_TOKENS`, `INIT_CLIENT_API_TOKENS`). lms-books reads the client token through `configtree` as `unleash.api-token`. |
| Unleash client | `services/lms-books/.../configuration/UnleashClientConfig.java` | `DefaultUnleash` bean from the properties `unleash.url`, `unleash.api-token`, `unleash.environment`, `unleash.refresh-seconds` (5). |
| Endpoint | `services/lms-books/.../bookmanagement/api/BookSummaryController.java` | Checks `books.summary` with an Unleash context whose `userId` is the JWT subject (`<id>,<username>`). Flag off: 404. Flag on: 200 with `BookSummary`. |
| Summary content | `services/lms-books/.../bookmanagement/model/BookSummary.java` | ISBN, title, author names, genre and the first 200 characters of the description. No new persistence. |
| Flags as code | `infra/ci/flags.sh` | Declares the flags and changes their state through the Unleash admin API. |
| Kill-switch measurement | `infra/ci/killswitch.sh`, `infra/ci/killswitch-probe.js` | Turns the flag off and measures the time until the first 404. |

## 2. Flags as code

`flags.sh` is the only path that changes a flag. Each change is written with a UTC timestamp in a log file (`FLAGS_LOG`).

| Command | Effect in the Unleash environment `production` of the stack |
|---|---|
| `flags.sh <env>` | Creates every declared flag (`books.summary`, type `release`) that does not exist. A new flag is off. An existing flag is kept as it is. The lms-books pipeline runs this command after each deploy to dev, staging and prod. |
| `flags.sh <env> internal books.summary <user,user>` | Replaces the strategies with one `default` strategy and the constraint `userId STR_ENDS_WITH ,<username>`. Turns the flag on. |
| `flags.sh <env> on books.summary` | Replaces the strategies with one `default` strategy without constraints. Turns the flag on for every user. |
| `flags.sh <env> off books.summary` | Turns the flag off. This is the kill switch. The strategies are kept, so `on` or `internal` restores the earlier exposure. |
| `flags.sh <env> state books.summary` | Prints the flag, whether it is enabled and its strategies. |

The admin token comes from `UNLEASH_ADMIN_TOKEN` (Jenkins credential `unleash-admin-token`) or from the git-ignored `infra/stack/local.secrets.env`.

## 3. Flag states and their effects

| State | Unleash configuration | Reader in the target list | Any other authenticated user | Deployment change |
|---|---|---|---|---|
| S0 dark launch | Flag exists, off | 404 | 404 | None. The code is deployed in prod. |
| S1 internal users | On, `userId STR_ENDS_WITH ,<username>` | 200 + summary | 404 | None |
| S2 every user | On, no constraint | 200 + summary | 200 + summary | None |
| S3 killed | Off, strategies kept | 404 | 404 | None |

The 404 body of a dark or killed feature is the same body that lms-books returns for any unknown resource. A client therefore cannot see whether the endpoint exists. An unauthenticated request receives 401 in every state, as for the other book endpoints.

## 4. Dark launch

The endpoint is part of the lms-books image. The pipeline deploys that image to prod automatically (service A). The flag is created off by `flags.sh prod` in the same pipeline run. The feature is therefore in production but not exposed (S0). Exposure then changes only through `flags.sh`, in the order S0 → S1 → S2, and never through a new image.

## 5. Kill switch

`killswitch.sh <env>` requires S1 or S2 for the probe user. It starts a k6 probe (one virtual user, one request every 100 ms), waits 3 s, records the time in milliseconds and runs `flags.sh <env> off books.summary`. The probe stops at the first 404. The kill-switch time is the first 404 time minus the off time. The image digest and the tasks of `lms-<env>_lms-books` do not change.

The upper limit of the kill-switch time is about the refresh interval (5 s) plus one request. Each lms-books instance polls Unleash on its own schedule, so with N instances the feature is gone from all instances after at most one interval.

## 6. Refresh-interval trade-off

| Interval | Kill-switch time | Load on Unleash | Remark |
|---|---|---|---|
| 1 s | ≤ ~1 s | 1 request/s per instance | Fast, but load grows with the instance count of #61. |
| **5 s (chosen)** | ≤ ~5 s | 0.2 request/s per instance | Same order as the availability target "no gap > 5 s"; negligible load. |
| 15 s (SDK default) | ≤ ~15 s | Lowest | Too slow for a kill switch. |

The flag is evaluated in memory, so the interval does not add latency to the request.

## 7. Risk of accidental exposure

| Risk | Mitigation |
|---|---|
| A flag is created on. | `flags.sh` creates flags off. Only `on` and `internal` enable a flag, and each call is logged. |
| Unleash is down when an instance starts. | The SDK evaluates an unknown flag as off, so the feature stays dark (fail closed). The SDK also keeps a backup file of the last state in the container temporary directory; a restarted container without that file starts dark. |
| Unleash is down while the flag is on. | The instances keep the last state in memory. The kill switch is not available until Unleash is back. This is the main operational risk; `docker service scale lms-<env>_lms-books=0` or a redeploy of the previous image are the fallbacks. |
| A wrong user list in `internal`. | The constraint uses the username suffix of the JWT subject; `flags.sh <env> state` shows the active list before the exposure is widened. |
| The admin token leaks. | It is a Swarm secret and a Jenkins credential, never in git. The client token in lms-books cannot change flags. |
| Different environments drift. | Each environment has its own Unleash and database. `flags.sh <env>` declares the same flags in each one, and a state change applies only to the named environment. |

## 8. Flag retirement

`books.summary` is a release flag, so it is temporary. #58 (gradual rollout) and #60 (A/B variants) reuse it. It is retired when the summary is at 100 % in prod for an agreed period with no kill-switch use:

1. Remove the flag check from `BookSummaryController`, so that the endpoint always answers (one commit, a normal pipeline run).
2. After that image is in prod, archive the flag in each environment through the Unleash admin API and remove it from `DECLARED_FLAGS` in `flags.sh`.
3. Remove the Unleash client only when no other flag is declared.

Unleash marks a release flag as potentially stale after 40 days; this marks the review point.

## 9. Evidence

| Path | Content |
|---|---|
| `raw/local/states.txt` | Local run: the flag state and the HTTP response of `GET /api/books/9789720706386/summary` for a listed user and another user, in S0, S1 and S2. |
| `raw/local/killswitch/` | Local kill-switch run: `killswitch.txt` (off time, first 404 time, **4,562 ms**), the probe result (64 × 200, then 404) and the flags log. |
| `raw/local/flags.log` | Timestamps of the state changes. |
| `raw/local/runtime.txt` | Jar SHA-256, process start time (one JVM for every state) and image digests. |

The local runs used the lms-books jar of commit `f5538db` with an in-memory database and a local Unleash 8.4.0 with Postgres (Docker Compose, removed afterwards). The JWTs were signed with the development key of lms-books. The k6 container reached the jar through `host.docker.internal` (`PROBE_BOOKS_URL`). The stand-in host run (prod, image digest before and after each state) is listed in §10.

## 10. Stand-in host run

Image of the run: lms-books-ci/main #64, commit `0cb8e5d`, `lms-books@sha256:dd6852f7…` in `lms-prod` (2 instances). The run started from the laptop: `flags.sh` reached the prod Unleash through an SSH tunnel to port 8242 of the stand-in host, and the k6 container ran on the stand-in host (`DOCKER_HOST=ssh://lms-remote`, `--network host`). The small blue/green stack `lms-bgtest` of #55 ran on the outer Docker engine at the same time.

The pipeline created the flag in every environment: `Flag books.summary created in dev|staging|prod, off` (console of #64).

| State | Flag (from `flags.sh prod state`) | `maria@gmail.com` | `manuel@gmail.com` |
|---|---|---|---|
| S0 dark launch | off, no strategy | 404 | 404 |
| S1 internal (`internal … maria@gmail.com`) | on, `userId STR_ENDS_WITH ,maria@gmail.com` | 200 + summary | 404 |
| S2 every user (`on`) | on, no constraint | 200 + summary | 200 + summary |
| S3 killed (`killswitch.sh prod`) | off, strategy kept | 404 | 404 |

Kill switch in prod: off sent at 1798593250985 ms, first 404 at 1798593255857 ms, **4,872 ms**. The probe received 66 × 200 and then 404. The off time comes from the laptop clock and the first 404 from the stand-in host clock; their offset was 16–23 ms (`clock-offset.txt`), below 0.5 % of the result. The result is below the bound of one refresh interval (5 s) plus one request.

The service image and the two task IDs of `lms-prod_lms-books` are identical before S0 and after S3 (`states.txt`, first and last block): the exposure changed four times without a deployment.

| Path | Content |
|---|---|
| `raw/prod/states.txt` | Image and tasks before and after; flag state and responses of both users in S0–S3. |
| `raw/prod/killswitch-run.txt`, `raw/prod/killswitch/` | Kill-switch result, probe result and log, flags log. |
| `raw/prod/flags.log` | UTC timestamps of the state changes. |
| `raw/prod/clock-offset.txt` | Offset between the two clocks of the measurement. |

## 11. Critical evaluation

- **Reproducibility.** The kill switch was measured twice, in a local run (4,562 ms) and in prod on the stand-in host (4,872 ms). Both are below the bound of one refresh interval plus one request (§5). The image and the task IDs did not change across four exposure changes (§10).
- **Limits of the measurement.** Each run has one probe user and one request every 100 ms, so the result is a time to the first 404 on one path, not the time until no instance serves the feature. With two instances that poll Unleash independently, a second instance can still serve the feature for up to one interval after the first 404 (§5).
- **Main risk.** The kill switch depends on Unleash. While Unleash is down, the last state stays in memory and the switch is unavailable (§7). The fallbacks (scale to 0, redeploy) are deployments and are slower.
- **Conditions of applicability.** Flags fit features that can be switched off without data migration, such as the read-only summary endpoint. A flag around a change of the data model would not remove the effect of writes that already happened.
- **Revisit when** more release flags exist: the retirement procedure (§8) then needs a regular review, and the 5 s interval needs a new check of the load on Unleash per instance (§6).
