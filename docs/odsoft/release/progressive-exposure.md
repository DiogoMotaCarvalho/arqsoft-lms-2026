# Progressive exposure of `books.summary` with automatic revocation (#58)

Rubric ODSOFT 4.1 and 4.2. Builds on the Unleash setup and the flag `books.summary` of #57 (`docs/odsoft/feature-flags/README.md`), on the k6 probes of #57, #59 and #60, and on the step validation of the canary rollout (#55, `docs/odsoft/rollout/canary.md`). The internal/beta and A/B strategies (#59, #60) are out of scope.

## 1. Strategy

The summary endpoint `GET /api/books/{isbn}/summary` is deployed dark (flag off, 404 for every user). Progressive exposure releases it to a growing share of the users: 10 % → 25 % → 50 % → 100 %. Each step is validated under load before the next step. A failed step revokes the feature to 0 % and the script verifies the safe behaviour (404). No image, replica or route changes. Only the Unleash strategy changes.

| Aspect | Canary rollout (#55) | Progressive exposure (this document) |
|---|---|---|
| What is exposed | A new image | A feature in the running image |
| Unit of the split | Request (Traefik weights) | User (Unleash hash of `userId`) |
| Change mechanism | Traefik dynamic routes, new service | Unleash strategy, no deployment |
| Rollback | Route back to the stable service | Rollout percentage to 0 % |
| Time to take effect | Traefik file reload (about 1 s) | SDK poll interval (5 s) |

```mermaid
sequenceDiagram
  participant S as progressive-release.sh
  participant U as Unleash
  participant B as lms-books (SDK poll 5 s)
  participant K as k6 (Y req/s, 200 users)
  S->>U: flexibleRollout 0 %
  S->>K: start traffic (phase before)
  loop step in 10 25 50 100
    S->>U: rollout = step (PUT, in place)
    U-->>B: next poll
    S->>S: wait 7 s, then measure the step window
    alt error % <= 1 and p95 <= 500 ms
      S->>S: next step
    else
      S->>U: rollout = 0 % (revocation)
      S->>S: wait 7 s, verify window: 0 x 200, 0 errors
    end
  end
  S->>K: stop traffic (phase after), per-phase report
```

## 2. Components

| Element | Location | Role |
|---|---|---|
| `flags.sh <env> rollout <flag> <percent>` | `infra/ci/flags.sh` | Sets one `flexibleRollout` strategy with `rollout = <percent>`, `stickiness = userId`, `groupId = <flag>`, and turns the flag on. When the strategy exists, it is updated in place (`PUT`), so there is no moment without a strategy. The change is logged with a UTC timestamp. `rollout-state` prints the strategy. |
| `progressive-release.sh <env> <flag> [out-dir]` | `infra/ci/progressive-release.sh` | Runs the release: before phase, steps, validation, revocation, after phase, report. Exits 1 when the release is revoked. |
| k6 traffic | `performance/load/progressive/progressive.js` | Constant arrival rate on the summary endpoint. Each request picks one of N users at random and carries the tag `user`. Statuses 200 and 404 are expected; any other status is an error. Raw results go to a k6 CSV. |
| `progressive-metrics.sh <csv> <from> <to>` | `infra/ci/progressive-metrics.sh` | For a time window: requests, 200, 404, errors, error %, exposed %, users, exposed users, p95. Used for the gate and for the per-phase report. |
| Demo patch | `docs/odsoft/ci/demo/ci-fail-summary.patch` | The exposed summary answers 500 for the ISBNs with `hashCode mod 5 = 0` (2 of the 10 bootstrap books). Unexposed users still get 404. |

Parameters (environment variables):

| Variable | Default | Meaning |
|---|---|---|
| `PROGRESSIVE_STEPS` | `10 25 50 100` | Rollout percentages |
| `PROGRESSIVE_RATE` | `120` | Traffic rate in req/s. Provisional value of Y (`docs/P2-CONTEXT.md`) until the load campaign of #61 fixes it. |
| `PROGRESSIVE_STEP_SECONDS` | `60` | Validation window of a step |
| `REFRESH_WAIT_SECONDS` | `7` | Wait after a flag change, so that every instance has polled (interval 5 s) |
| `PROGRESSIVE_MAX_ERROR_PERCENT` / `PROGRESSIVE_MAX_P95_MS` / `PROGRESSIVE_MIN_REQUESTS` | `1` / `500` / `10` | Gate of a step |
| `PROGRESSIVE_BEFORE_SECONDS` / `PROGRESSIVE_AFTER_SECONDS` / `PROGRESSIVE_VERIFY_SECONDS` | `30` / `30` / `15` | Before, after and safe-state windows |
| `PROGRESSIVE_USERS`, `SEED_PASSWORD` | `200` | Distinct users: the seed readers `seed.reader<i>@example.org` log in through lms-authnusers |
| `PROGRESSIVE_TOKENS_FILE` | none | JSON list of JWTs instead of a login |
| `PROGRESSIVE_ISBNS` | seed ISBNs | Comma list of ISBNs |
| `K6_BIN` | none | Native k6 instead of the pinned k6 container |

## 3. Exposure share and stickiness

Unleash computes a hash of `groupId` and `userId` and exposes the user when the normalised hash is below the rollout. The `userId` is the JWT subject (`<id>,<username>`). Therefore:

- The exposure of a user is stable between requests and between instances.
- The rollout is monotonic: a user exposed at 10 % stays exposed at 25 %, 50 % and 100 %, because the threshold only rises. A user never loses the feature during the release.
- The measured share is the share of the 200 test users, which is a sample. With 200 users, the expected spread at 10 % is about ±2 percentage points.

## 4. Gate, revocation and safe state

A step passes when its window has at least `PROGRESSIVE_MIN_REQUESTS` requests, an error rate ≤ 1 % and a p95 ≤ 500 ms. The window starts 7 s after the change, so that requests served by the previous state do not count. The error rate is measured on all summary requests of the window, so that it is the error rate that the users see.

When a step fails, the script sets the rollout to 0 % (the flag stays on with a 0 % strategy, so the next release can start from the same strategy), waits 7 s and measures a verification window. The safe state is verified when that window has requests, no 200 and no error. The result is written to `result.txt`.

## 5. Local results

Run: lms-books jar of `cd722b4` with the bootstrap profile (in-memory database, 10 books), local Unleash 8.4.0 with Postgres (Docker Compose, removed afterwards), native k6, 200 synthetic users with JWTs signed with the development key. Rate 120 req/s. Steps of 30 s, before and after phases of 15 s (shorter than the defaults, to keep the local run short). Details in `raw/progressive/local/runtime.txt`.

### 5.1 Clean run to 100 % (`raw/progressive/local/clean/`)

Per phase (whole phase, including the 7 s after each change):

| Phase | Requests | 200 | 404 | Errors | Exposed requests | Exposed users | p95 ms |
|---|---|---|---|---|---|---|---|
| before (0 %) | 1,820 | 0 | 1,820 | 0 | 0.0 % | 0 / 200 | 4.5 |
| step-10 | 4,440 | 336 | 4,104 | 0 | 7.6 % | 16 / 200 | 4.8 |
| step-25 | 4,559 | 905 | 3,654 | 0 | 19.9 % | 46 / 200 | 4.7 |
| step-50 | 4,559 | 2,140 | 2,419 | 0 | 46.9 % | 97 / 200 | 4.3 |
| step-100 | 4,560 | 4,250 | 310 | 0 | 93.2 % | 200 / 200 | 3.6 |
| after (100 %) | 1,854 | 1,854 | 0 | 0 | 100.0 % | 200 / 200 | 3.3 |
| during (all steps) | 18,118 | 7,631 | 10,487 | **0** | 42.1 % | 200 / 200 | 4.4 |

Validation windows (`step-*.txt`): exposed requests 8.2 %, 22.0 %, 48.5 % and 100.0 %. All gates passed with 0 errors and p95 below 5 ms. The 310 requests with 404 in the step-100 phase fall in the 7 s before the next poll, and are excluded from the gate.

Availability: 0 failed requests out of 21,792 over the whole run (before, during, after). No interruption was observed under these conditions.

### 5.2 Induced failure and revocation (`raw/progressive/local/failure/`)

Same run with the jar built with `ci-fail-summary.patch`:

| Phase | Requests | 200 | 404 | Errors | Error % | Exposed users | p95 ms |
|---|---|---|---|---|---|---|---|
| before (0 %) | 1,740 | 0 | 1,740 | 0 | 0.00 | 0 | 5.3 |
| step-10 | 4,560 | 279 | 4,230 | 51 | 1.12 | 16 | 4.9 |
| revocation | 2,640 | 56 | 2,577 | 7 | 0.27 | 15 | 4.7 |
| after (0 %) | 1,911 | 0 | 1,911 | 0 | 0.00 | 0 | 4.8 |

- The validation window of step 10 measured 44 errors in 3,600 requests (1.22 %), above the limit of 1 %. The step failed and the script set the rollout to 0 % at 01:43:15.
- The last 200 and 500 responses were observed about 5 s after the revocation (one poll interval).
- The verification window (15 s, 1,738 requests) had 0 × 200 and 0 errors: the safe state was verified. Steps 25, 50 and 100 were not run.
- Total exposure to the fault: 16 users, 58 failed requests, about 43 s (38 s of step 10 and 5 s of propagation).

## 6. False alarms and recovery failures

| Risk | Cause | Effect | Mitigation |
|---|---|---|---|
| False alarm on a small step | At 10 %, few requests are exposed. The error rate is computed on all requests, so a fault limited to the exposed users is diluted by the 404s. A short window can also hold a burst that is not representative. | A healthy release is revoked; or a faulty one passes (see next row). | Minimum number of requests; window of 60 s by default; repeat the step before a revocation if needed. |
| Missed fault (false negative) | Dilution: in §5.2, about 15 % of the exposed requests failed, but the measured rate was only 1.22 %. A fault in fewer ISBNs, or a smaller exposed share, would stay below 1 %. | The fault reaches a larger share at the next step. | A second gate on the error rate of the exposed requests only (5xx / (200 + 5xx)). It is not used now, to keep the gate of the spec; the data is in the CSV. |
| Noisy p95 | The p95 depends on the host and the rest of the load, not only on the feature. | False alarm from an unrelated slowdown. | Compare with the before phase; the limit of 500 ms is far above the measured 5 ms. |
| Revocation not applied | Unleash or its database is down, or the admin token is wrong. `flags.sh` then fails. | The feature stays exposed. | The script stops with an error (`set -e`); the kill switch (`flags.sh <env> off`) and a restart of Unleash are the manual fallback. |
| Revocation applied but not seen | An instance cannot poll Unleash. The SDK keeps its last known state. | That instance keeps the feature exposed. | The verification window measures the responses, not the flag state, so it reports "safe state not verified". |
| Fault not caused by the feature | The induced fault in a shared dependency also hits unexposed users. | Revocation does not remove the errors. | The safe-state check requires 0 errors, so it fails and reports it; the deployment rollback (#55) is then the right action. |
| Sample of users | 200 test users hash into the buckets with a spread of about ±2 points. | The measured share differs from the target (8.2 % at 10 %). | Report the measured share and the exposed users, not only the target. |

## 7. Limits

- Local run, one JVM, in-memory database, native k6 on the same machine. The latencies are lower than in the Swarm stack.
- Synthetic users and a fixed set of 10 books. The traffic does not reproduce real usage.
- One run of each scenario; the steps were 30 s, not the default 60 s.
- Y = 120 req/s is provisional.

## 8. Evidence

| Path | Content |
|---|---|
| `raw/progressive/local/clean/` | `state-before.txt`, `flags.log` (flag states over time), `events.txt` (phase start times, epoch s), `step-*.txt` (validation windows), `phase-metrics.txt`, `result.txt`, `k6.log`, `traffic-requests.csv.gz` (one row per request: time, status, user) |
| `raw/progressive/local/failure/` | The same files for the induced-failure run, plus `safe-state.txt` |
| `raw/progressive/local/runtime.txt` | Commit, jar SHA-256 values, process start times, image digest, k6 version, users, parameters |

## 9. Stand-in host run (pending)

1. Prerequisites of #57 §10 (Unleash secrets, pipeline run that deploys prod and runs `flags.sh prod`). Seed readers and `SEED_PASSWORD` of #61 in prod.
2. Before: `docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}}' lms-prod_lms-books` and `docker service ps lms-prod_lms-books`.
3. Clean run (about 6 min): `DEPLOY_HOST=<host> SEED_PASSWORD=<...> sh infra/ci/progressive-release.sh prod books.summary docs/odsoft/release/raw/progressive/prod/clean`.
4. Induced failure: apply `ci-fail-summary.patch` on a demo branch, deploy it to prod through the pipeline, then run the script again with the output `docs/odsoft/release/raw/progressive/prod/failure` (about 2 min); revert the patch and deploy again.
5. After: the two commands of step 2, then `flags.sh prod off books.summary`.
