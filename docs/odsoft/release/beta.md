# Release strategy: internal/beta release of `books.summary` (#59)

Author: diogo. Rubric ODSOFT 4.4 (individual). Builds on the Unleash setup of #57 (`docs/odsoft/feature-flags/README.md`). The A/B release of the same flag (#60) is out of scope.

## 1. Strategy

The feature `GET /api/books/{isbn}/summary` is already deployed dark in every environment (flag `books.summary` off). The internal/beta release exposes it only to a named list of users. All other users keep the dark behaviour (404). No image or deployment changes.

| Aspect | Internal/beta release (this document) | A/B release (#60) |
|---|---|---|
| Who gets the feature | A fixed, named list of user ids | A share of all users, split into variants |
| Selection | Explicit membership, decided by people | Random, sticky assignment by Unleash |
| Purpose | Early feedback and fault detection by trusted users before a wider exposure | Comparison of variants on a representative population |
| Statistical claim | None about the population; qualitative signal | Comparison between groups |

```mermaid
flowchart LR
  list[infra/ci/flags/books.summary.beta] -->|flags.sh env beta books.summary| unleash[Unleash: default strategy + userId constraint]
  unleash -->|poll 5 s| books[lms-books]
  beta[Beta user JWT sub 1,maria@gmail.com] -->|GET summary| books -->|200| beta
  rest[Other user JWT sub 2,manuel@gmail.com] -->|GET summary| books -->|404| rest
```

## 2. Beta list as code

| Element | Location | Role |
|---|---|---|
| Beta list | `infra/ci/flags/books.summary.beta` | One username per line. A change to the audience is a reviewed commit, so the git history is the audit trail of who had access and when. Current list: `maria@gmail.com` (a librarian, that is, an internal staff user). |
| `flags.sh <env> beta books.summary` | `infra/ci/flags.sh` | Reads the list, replaces the strategies with one `default` strategy and the constraint `userId STR_ENDS_WITH ,<username>` for each listed user, and turns the flag on. The change is logged with a UTC timestamp in `FLAGS_LOG`. |
| `beta.sh <env> [out-dir]` | `infra/ci/beta.sh` | Applies the beta list, waits one refresh interval, verifies inclusion and exclusion, then runs the k6 scenario. |
| k6 scenario | `infra/ci/beta-probe.js` | Two scenarios, `beta` and `rest`, each with 2 virtual users and one request every 200 ms for 60 s. Every request carries the tag `audience`. |

The user id in the Unleash context is the JWT subject `<id>,<username>`. The constraint matches the username suffix, so the list stays readable and does not depend on database ids that differ between environments.

Rollback of the beta: `flags.sh <env> off books.summary` (kill switch, #57). Widening: `flags.sh <env> on books.summary`, or the gradual or A/B strategies (#58, #60).

## 3. Verification and metrics

`beta.sh` fails before the load run if the beta user does not get 200 or the other user does not get 404. The k6 thresholds then require, per audience:

| Threshold | beta | rest |
|---|---|---|
| Expected status (check) | 100 % 200 | 100 % 404 |
| `http_req_failed` (status other than 200 or 404) | 0 | 0 |
| `server_errors` (5xx or no response) | 0 | 0 |
| p95 latency | < 500 ms | < 500 ms |

A 404 counts as expected for the rest audience, because it is the correct behaviour of an unexposed feature. It is not an error.

## 4. Local results

Run: lms-books jar of `d45e88a` with an in-memory database and the bootstrap data, local Unleash 8.4.0 with Postgres (Docker Compose, removed afterwards), k6 0.54.0. JWTs signed with the development key of lms-books.

Inclusion (`raw/beta/local/before.txt`, `inclusion.txt`):

| Step | Flag state | Beta user | Other user |
|---|---|---|---|
| Before | off, no strategy | 404 | 404 |
| After `flags.sh local59 beta books.summary` | on, `userId STR_ENDS_WITH ,maria@gmail.com` | **200** | **404** |

Load per audience (`raw/beta/local/beta.json`, 60 s, 2 virtual users each):

| Audience | Requests | Requests/s | Expected status | Errors (failed / 5xx) | p50 ms | p90 ms | p95 ms | max ms |
|---|---|---|---|---|---|---|---|---|
| beta (200) | 586 | 9.76 | 100 % | 0 / 0 | 3.33 | 5.11 | 6.59 | 23.53 |
| rest (404) | 586 | 9.76 | 100 % | 0 / 0 | 3.34 | 5.02 | 5.94 | 15.32 |

A negative run with the beta token in both audiences stopped at the inclusion check ("the other user gets 200"), so a wrong list cannot pass unnoticed.

## 5. Interpretation, bias and limits

- **Exposure is correct.** Every beta request received the summary and every other request received 404. No request of the rest audience saw the feature, so the exclusion holds under concurrent load and not only for a single request.
- **The feature adds no measurable cost here.** The latency of the beta audience (summary built from the book) is within about 1 ms of the 404 path at p50 and p90. The flag is evaluated in memory, so the strategy itself adds no network call.
- **Small and unrepresentative audience.** The beta list holds one user, and that user is a librarian. Staff users are more tolerant, know the system, and use it differently from readers. Their absence of complaints or errors is not evidence that readers will accept the feature.
- **Selection bias.** The members are chosen, not sampled. A difference in a metric between beta and rest can come from who the users are, not from the feature. The comparison is therefore a sanity check (errors, latency in the same order), not an estimate of the effect of the feature. A/B testing (#60) addresses that question.
- **Synthetic traffic.** The load is generated by k6 with a fixed ISBN and a constant rate. It does not reproduce real usage, cache effects or the mix of other endpoints.
- **Single local run.** One JVM, an in-memory database, no network between client and service. The absolute latencies are lower than in the Swarm stack; only the relative comparison between audiences is meaningful.
- **Small numbers.** About 600 requests per audience give a stable p95, but the max is a single sample and is not compared.
- **The rest audience measures the 404 path.** Its latency is a baseline of the same endpoint without the feature, not the latency of the rest of the application.

## 6. Contribution

diogo: the beta list as code (`infra/ci/flags/books.summary.beta`), the `beta` command of `flags.sh`, `beta.sh`, `beta-probe.js`, the local runs and this document. The Unleash setup, the flag and the endpoint come from #57.

## 7. Evidence

| Path | Content |
|---|---|
| `raw/beta/local/before.txt` | Flag created off; both users get 404. |
| `raw/beta/local/inclusion.txt` | Beta list, flag state with the constraint, beta user 200, other user 404. |
| `raw/beta/local/beta.json` | Requests, rate, expected-status rate, errors and latency per audience. |
| `raw/beta/local/k6.log` | k6 output with the threshold results. |
| `raw/beta/local/flags.log` | UTC timestamps of the flag changes. |
| `raw/beta/local/runtime.txt` | Commit, jar SHA-256, process start, image digests, JWT subjects. |

## 8. Stand-in host run

Image of the run: lms-books-ci/main #64, commit `0cb8e5d`, `lms-books@sha256:dd6852f7…` in `lms-prod` (2 instances). The run started from the laptop: `flags.sh` reached the prod Unleash through an SSH tunnel to port 8242 of the stand-in host, and the k6 container ran on the stand-in host (`DOCKER_HOST=ssh://lms-remote`, `--network host`). The small blue/green stack `lms-bgtest` of #55 ran on the outer Docker engine at the same time.

Inclusion (`raw/beta/prod/inclusion.txt`): after `flags.sh prod beta books.summary` the flag is on with `userId STR_ENDS_WITH ,maria@gmail.com`; the beta user receives **200** and the other user **404**.

Load per audience (`raw/beta/prod/beta.json`, 60 s, 2 virtual users each):

| Audience | Requests | Requests/s | Expected status | Errors (failed / 5xx) | p50 ms | p90 ms | p95 ms | max ms |
|---|---|---|---|---|---|---|---|---|
| beta (200) | 570 | 9.47 | 100 % | 0 / 0 | 6.3 | 16.7 | 20.8 | 148.0 |
| rest (404) | 574 | 9.53 | 100 % | 0 / 0 | 5.5 | 14.8 | 21.1 | 265.8 |

Every threshold of section 3 passed. The latencies are higher than in the local run because the requests cross the Swarm ingress and two instances, but the two audiences stay within about 1 ms at p50 and p95. The conclusions of section 5 hold; the run adds the confirmation that the exclusion holds with two instances that poll Unleash independently.

The image and the two tasks of `lms-prod_lms-books` did not change (`runtime-before.txt`, `runtime-after.txt`). After the run, `flags.sh prod off books.summary` left the flag off (`after-off.txt`).

| Path | Content |
|---|---|
| `raw/beta/prod/run.txt`, `inclusion.txt`, `beta.json`, `k6.log`, `flags.log` | Output of `beta.sh prod`. |
| `raw/beta/prod/runtime-before.txt`, `runtime-after.txt` | Image and tasks before and after. |
| `raw/beta/prod/after-off.txt` | Flag state after the beta. |
