# Release strategy: A/B testing of the book summary (#60)

Author: **diogo** (rubric ODSOFT 4.4, individual). The internal/beta release strategy (#59), also by diogo, is a separate document (`beta.md`).

This document describes an A/B release of `GET /api/books/{isbn}/summary` in lms-books. The release uses Unleash variants on the flag `books.summary` of #57. Every authenticated user receives the feature, but each user is assigned to one of two response formats. The assignment is stable per user. The two variants are then compared with metrics per variant.

## 1. Difference from the other release strategies

| Strategy | Who receives the feature | Question that it answers | Flag command |
|---|---|---|---|
| Dark launch (#57) | Nobody | Is the code deployed without exposure? | `flags.sh <env>` |
| Internal/beta (#59) | A named group of users | Does the feature work for trusted users before the others? | #59 |
| Gradual rollout (#58) | A growing percentage | Does the feature stay healthy as the exposure grows? | #58 |
| **A/B (#60)** | **Every user, in two groups of about 50 %** | **Which of two versions of the feature is better on measured criteria?** | `flags.sh <env> ab books.summary` |

Beta and gradual rollout decide *whether* a user sees the feature. A/B decides *which version* a user sees while every user sees the feature.

## 2. Variants

| Variant | Body of a 200 response | Class |
|---|---|---|
| A (control) | `{"isbn", "title", "authors", "genre", "excerpt"}`: the current summary format of #57 | `BookSummary` |
| B (treatment) | `{"authors", "genre", "title", "isbn", "excerpt"}`: the same values, authors and genre first | `AuthorsFirstSummary` |

Each 200 response has the header `X-Books-Summary-Variant: A` or `B`. A client and the measurement can therefore identify the variant without parsing the body. Variant B has the same values as variant A. Only the order of the fields changes, so a client that reads fields by name works with both variants.

```mermaid
flowchart LR
  client[Client with JWT] -->|GET /api/books/isbn/summary| ctrl[BookSummaryController]
  ctrl -->|getVariant books.summary, userId = JWT subject| sdk[Unleash client in memory]
  sdk -->|feature off| nf[404]
  sdk -->|variant B| b[200 AuthorsFirstSummary + header B]
  sdk -->|variant A, or on without variants| a[200 BookSummary + header A]
  ctrl -->|counter books.summary.variant variant=A or B| meter[Micrometer]
```

The controller makes one evaluation per request: `unleash.getVariant("books.summary", context)`. The result gives the flag state (`isFeatureEnabled`) and the variant. One evaluation avoids a case where the flag state and the variant come from two different Unleash snapshots.

| Flag state | Response |
|---|---|
| Off (dark launch, kill switch) | 404, as in #57 |
| On without variants (`on`, `internal`, gradual rollout) | 200, variant A |
| On with the A/B strategy | 200, variant A or B |

Therefore the A/B strategy does not change the behaviour of the other release strategies. They keep variant A, the current format.

## 3. Assignment and stickiness

`flags.sh <env> ab books.summary` replaces the strategies of the flag with one `default` strategy without constraints and with two strategy variants:

```json
{"name":"default","constraints":[],"variants":[
  {"name":"A","weight":500,"weightType":"variable","stickiness":"userId"},
  {"name":"B","weight":500,"weightType":"variable","stickiness":"userId"}]}
```

Unleash computes a hash of the flag name and the `userId` of the context. The hash selects the variant. The `userId` is the JWT subject (`<id>,<username>`). Therefore:

- The same user receives the same variant on every request, on every lms-books instance and after a restart. No session state is necessary.
- The split is about 50/50 over many users. `AB_WEIGHT_B` (default 500 of 1000) changes the share of B, for example to start with a small treatment group.
- `flags.sh <env> ab-state books.summary` prints the strategies and their variants. `flags.sh <env> off books.summary` is still the kill switch for both variants.

## 4. Metrics

| Metric | Source | Per variant |
|---|---|---|
| Users per variant (split) | k6 `ab_users`, one request per user in the k6 setup | Tag `variant` |
| Stickiness | k6 `ab_sticky`: the variant of each load request equals the variant of the same user in the setup | Rate (must be 1) |
| Response time | k6 `ab_duration` (avg, p95) | Tag `variant` |
| Error rate | k6 `ab_errors` (status other than 200) | Tag `variant` |
| Payload size | k6 `ab_payload_bytes` (bytes of the body) | Tag `variant` |
| Requests served per variant (server side) | Micrometer counter `books.summary.variant{variant}` in lms-books | Tag `variant` |

The k6 script reads the variant from the response header and tags each sample with it. A request without the header (for example an error) has the tag `variant=none`. These requests count in the error rate of the run but not in the stickiness.

`infra/ci/ab-test.sh <env> <out-dir>` runs the scenario and writes `summary.json`, `k6.log` and `ab.txt` (split, stickiness and the metrics per variant):

| Variable | Default | Meaning |
|---|---|---|
| `AB_USERS` | 200 | Number of distinct users. Without `AB_TOKENS_FILE`, the script logs in the seed readers `seed.reader<i>@example.org` (`SEED_PASSWORD`). |
| `AB_TOKENS_FILE` | none | JSON list of JWTs, one per user, instead of a login. |
| `AB_RATE`, `AB_DURATION` | 20/s, 2m | Constant arrival rate of the load phase. Each request uses a random user. |
| `AB_ISBN` | seed ISBN of each user | Book of the summary. |
| `K6_BIN` | none | Native k6 binary instead of the pinned `grafana/k6:0.54.0` container. |

## 5. Local result

The local run used the lms-books jar of commit `150850b` (in-memory database, bootstrap data), a local Unleash 8.4.0 with Postgres (Docker Compose, removed afterwards) and 500 synthetic users. The JWTs were signed with the development key of lms-books, with the subjects `<1000+i>,ab.user<i>@example.org`. The load was 20 requests/s for 3 min on one book (`9789720706386`).

| Measure | Variant A | Variant B |
|---|---|---|
| Users | 247 (49.4 %) | 253 (50.6 %) |
| Requests | 1,839 | 1,761 |
| Response time avg / p95 | 2.43 ms / 3.31 ms | 2.43 ms / 3.22 ms |
| Error rate | 0 % | 0 % |
| Payload | 348 bytes | 348 bytes |
| Stickiness | 100 % of 3,600 requests | |

Interpretation:

1. **Split.** With 500 users and p = 0.5, the standard deviation of the B count is √(500 × 0.25) ≈ 11.2. The observed deviation is 3 users (z ≈ 0.27). The split is therefore consistent with the configured 50/50.
2. **Stickiness.** Every load request of a user received the variant that the user received in the setup. `raw/ab/local/states.txt` also shows three requests for each of six users, with the same variant each time, and the same variant again after a kill switch (`off`) and a new `ab`. The hash depends only on the flag name and the user, so a reapplied strategy gives the same assignment.
3. **Performance.** The difference between the variants is below 0.1 ms on the average and the p95. This difference is within the noise of one JVM on one laptop. Both variants have the same values and the same JSON size, so no difference in response time or payload was expected. The result confirms that the treatment has no technical cost.
4. **Decision.** On the measured technical criteria, both variants are equivalent. Thus, the technical metrics cannot select a winner. The decision between A and B requires a behaviour metric (section 6). Without that metric, the safe action is to keep A, the control, and to keep B only if a client reports a benefit.

An earlier run of the same scenario in the same JVM gave a p95 of 5.06 ms (A) and 5.11 ms (B). The second run was faster for both variants because the JVM was warm. Both variants receive requests at the same time in each run, so the warm-up affects both groups equally. A comparison of two runs at different times is not valid.

## 6. Bias and limits

| Limit | Effect | Mitigation |
|---|---|---|
| Synthetic users | The users are k6 virtual users. They do not read the summary, so the experiment cannot measure preference, comprehension or conversion. | The experiment validates the mechanism (assignment, stickiness, metrics) and the technical cost. A real A/B test needs a behaviour metric, for example a follow-up `GET /api/books/{isbn}` or a lending after the summary, per variant. |
| Uniform request pattern | Each request uses a random user and one book. Real users repeat requests and prefer popular books. | With `AB_ISBN` unset, each user requests a different seed book. A larger run in the stand-in host (section 8) covers more books. |
| Identical payload | Variant B only changes the order of the fields, so payload and serialisation cost are the same by design. | A variant with different content (for example without the excerpt) would show a payload difference; it is out of scope because it changes the contract. |
| Small sample, one machine | 500 users and 3 min on one JVM. Laptop noise is larger than the effect. | Report averages and p95 for both variants of the same run, never across runs. Repeat in the stand-in host with several instances. |
| Hash split | Unleash assigns by hash, not by alternation. A small group can deviate from 50 % by chance. | Use enough users; the z value is reported. |
| Subject format | The `userId` is the JWT subject. If the subject format changes, the assignment of every user changes. | Keep the subject stable during an experiment. |
| Interaction with other releases | `on`, `internal` and the gradual rollout replace the A/B strategy and return every exposed user to A. | Run A/B only after the gradual rollout reached 100 %; `flags.sh <env> ab-state` shows the active strategy. |
| Novelty effect | Real users can react to a change because it is new. | Not measurable with synthetic users; a real experiment needs a period of several days. |

## 7. Operation

1. The feature is in prod and on for every user (S2 of #57, or 100 % after #58).
2. `flags.sh prod ab books.summary`. The change is logged with a UTC timestamp. No image or task changes.
3. `ab-test.sh prod docs/odsoft/release/raw/ab/prod` measures the split and the metrics per variant.
4. To end the experiment with A: `flags.sh prod on books.summary` (every user receives A). To end with B, change the default format in `BookSummaryController` in a normal pipeline run and then run `on`. In both cases the A/B strategy is removed.
5. At any time `flags.sh prod off books.summary` removes the feature for both groups (kill switch of #57).

## 8. Stand-in host run

Image of the run: lms-books-ci/main #64, commit `0cb8e5d`, `lms-books@sha256:dd6852f7…` in `lms-prod` (2 instances). The run started from the laptop: `flags.sh` reached the prod Unleash through an SSH tunnel to port 8242 of the stand-in host, and the k6 container ran on the stand-in host (`DOCKER_HOST=ssh://lms-remote`, `--network host`). The small blue/green stack `lms-bgtest` of #55 ran on the outer Docker engine at the same time.

Preparation:

- The prod data were seeded with `performance/load/seed.js` (1,700 checks passed, `raw/ab/prod/seed.txt`).
- The seed readers cannot log in on lms-authnusers (401 for `seed.reader001@example.org`; the double password encoding of lms-authnusers is recorded in the load report). The run therefore used `AB_TOKENS_FILE` with 500 JWTs for the subjects `<1000+i>,ab.user<i>@example.org`, signed with the prod JWT key from the git-ignored `infra/stack/local.secrets.env`, as in the local run. A test request with such a token returned 200 and the header `X-Books-Summary-Variant`. The tokens were not committed.
- `flags.sh prod on`, `ab` and `ab-state` (`raw/ab/prod/flags-setup.txt`): variants A and B, weight 500 each, stickiness `userId`.

Result (`raw/ab/prod/ab.txt`, 500 users, 20 requests/s, 3 min):

| Metric | A | B |
|---|---|---|
| Users | 244 | 256 (51.2 %) |
| Requests | 1,758 | 1,843 |
| Average latency | 3.50 ms | 3.55 ms |
| p95 latency | 5.75 ms | 5.79 ms |
| Error rate | 0 % | 0 % |
| Payload | 139.8 bytes | 139.8 bytes |
| Stickiness | 100 % of 3,601 requests | |

Interpretation: the deviation of B from 250 users is 6 (z ≈ 0.54), consistent with 50/50. Every request kept the variant of its user, with two instances that evaluate the flag separately. The difference between the variants is below 0.05 ms, as in the local run, so the conclusion of section 5 does not change. The payload is smaller than in the local run because the seed books have short descriptions.

The image and the tasks of `lms-prod_lms-books` did not change (`runtime-before.txt`, `runtime-after.txt`). After the run, `flags.sh prod on books.summary` removed the variants (`after-on.txt`).

Two earlier attempts of the same session produced no data and are not kept: a shell quoting error passed `"on books.summary"` as one argument to `flags.sh`, and the login of the seed readers failed with 401.

## 9. Evidence

| Path | Content |
|---|---|
| `raw/ab/local/ab.txt` | Strategy, split, stickiness and metrics per variant of the local run. |
| `raw/ab/local/summary.json`, `raw/ab/local/k6.log` | k6 summary export and output of the same run. |
| `raw/ab/local/states.txt` | Flag state and strategy, three requests for each of six users (variant, status, size, first field), kill switch and reapplied A/B. |
| `raw/ab/local/flags.log` | Timestamps of the flag changes. |
| `raw/ab/local/runtime.txt` | Commit, jar SHA-256, process start (one JVM for every state), Unleash image and k6 version. |
| `raw/ab/prod/ab.txt`, `summary.json`, `k6.log`, `run.txt` | Result of the stand-in host run (section 8). |
| `raw/ab/prod/flags-setup.txt`, `flags.log`, `after-on.txt` | Flag changes of the run. |
| `raw/ab/prod/runtime-before.txt`, `runtime-after.txt` | Image and tasks of `lms-prod_lms-books` before and after. |
| `raw/ab/prod/seed.txt` | Seed of the prod data. |

The local k6 ran natively (`K6_BIN=k6`) against `http://[::1]:10081`. On the local machine, another container published `127.0.0.1:10081`, and the k6 container could not reach the jar through `host.docker.internal`. The stand-in host run uses the pinned k6 container.

## 10. Implementation

| Element | Location |
|---|---|
| Variant selection, header, counter | `services/lms-books/.../bookmanagement/api/BookSummaryController.java` |
| Variant B body | `services/lms-books/.../bookmanagement/model/AuthorsFirstSummary.java` |
| Unit tests (mocked Unleash client) | `BookSummaryControllerTest` (off → 404, on without variants → A, variant A, variant B, counter per variant), `AuthorsFirstSummaryTest` (values and JSON field order) |
| Flags as code | `infra/ci/flags.sh` commands `ab` and `ab-state` |
| Measurement | `infra/ci/ab-test.sh`, `performance/load/ab-summary/ab.js` |
