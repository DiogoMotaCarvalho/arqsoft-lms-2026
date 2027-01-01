# Verification of the P2 Improvements (ARQSOFT)

This document records the independent measurement of the improvements U1, U2, U3, U6, U7 and U8 on the integration branch `improve/p2`. The ODSOFT items U4 and U5 are in `docs/odsoft/improvements/verification.md`. The targets are those of the improvement plan and are unchanged from the measurement protocol.

| Item | Code under test | Images |
|---|---|---|
| U1, U2, U3, U6 | `109e675` (merge of the fixer branches A–E) | built by `services/lms-gateway/scripts/arq-stack.sh build` from `109e675`; image ids in `docs/arqsoft/raw/38-lms-arq/2026-12-31-109e675/stack.txt` (for example lms-authnusers `sha256:b3b00f6d…`, lms-books `sha256:7ea6ca53…`) |
| U7 | `109e675` and `b9784b2` (pass), `138b9f2` (block) | built by the Jenkins job `arqsoft-ci` |
| U8 | `109e675` | none |

## 1. Summary of the Verdicts

| Item | Target | Before | After (median of 3 runs) | Verdict |
|---|---|---|---|---|
| U1 QS-PERF-01 hold | p95 ≤ 500 ms and errors ≤ 1 % on the hot paths at 1.5 × Y | p95 6,948 ms, errors 7.17 %; login p95 18,174 ms, 53.46 % errors | p95 12,435 ms, errors 0.15 %; login p95 20,824 ms, 0.46 % errors | **Not met** (errors met, p95 not met) |
| U2 QS-PERF-02 | book-read p95 with writes ≤ 1.25 × without | 7.8 × (`book_by_isbn`), 7.6 × (`books_by_title`) | 2.6 ×, 2.6 × | **Not met** (improved by a factor of about 3) |
| U3 QS-ELAST-01 effect | rules met, and p95 and errors lower after the scale-up | rules met; login errors 49.6–51.8 % | rules met; login errors 38.0–46.2 %; after the scale-up, login errors 60–74 % and p95 at the 10 s timeout | **Not met** (no capacity gain after the scale-up) |
| U6 QS-AVAIL-02 | errors ≤ 1 %, no interval > 5 s without success, update completed | no experiment | errors 0.00–0.01 %, longest interval 0.046–0.060 s, update completed after 54 s | **Met** |
| U7 CI contract gate | pipeline runs verify, contracts and `can-i-deploy`, and blocks on failure | manual run only | green build on `improve/p2`, red build in `Contract gate` on the breaking branch | **Met** |
| U8 ADR 0010 | ADR with alternatives and revisit conditions | none | ADR 0010 with 3 decision groups, alternatives, evidence and revisit conditions | **Met** |

## 2. Conditions

| Condition | Baseline | Verification | Same |
|---|---|---|---|
| Host | Darwin arm64, 12 CPUs, 28,326,985,728 bytes (`command.txt`) | the same (`command.txt` of each new folder) | Yes |
| k6 image | `grafana/k6:0.54.0@sha256:1f40432b…` | the same | Yes |
| Profiles and Y | `peak`, Y = 400, READERS = 100, the same STEPS; `arq-avail` peak with `LOGIN_SHARE=0.25` | the same | Yes |
| Data set | `seed.sh` (1,000 books, 2 copies per book) and the `seed` profile of lms-readers and lms-lendings | the same scripts | Yes |
| Runs | 3 | 3 | Yes |
| Fresh stack per run | `run.sh` removes and deploys `lms-arq` for each run | the same; `SKIP_BUILD=1` with the images of `109e675` | Yes |
| Elasticity stack | the stack left by the last run of the `arq-x2-reads` campaign | the same procedure | Yes |
| Other containers | `lms-p2-jenkins`, `lms-p2-pact-broker`, `lms-p2-pact-broker-db`, `lms-p2-remote` (no stack), `lms-p2-mailpit`, `otel-collector` | the same set; no Jenkins build ran during the campaigns (`run-*/docker-ps.txt`) | Yes |

Differences:

1. The `repository commit` in `command.txt` of the U1 and U2 campaigns is `3a3c2b9`. This commit adds only evidence files to `109e675`. The images of `109e675` were tagged with `3a3c2b9` before the campaign. The image ids are the same (`run-*/deploy.txt`).
2. The free disk space was 24–29 GB, against 55 GB for the baseline. The limit of the scripts is 15 GB.
3. The rolling-update script of Fixer C called `gaps.py` from the wrong folder, so the three runs ended without `summary.md` (exit code 2 after the load). The verifier corrected the path (`e58d0f2`) and produced `summary.md` with the same command that the script runs (`gaps.py raw.json events.log`). The load, the update and the raw data are not affected.
4. The runs took place on 31 December 2026 between 19:07 and 22:41 UTC. The baseline runs took place at night on 30 and 31 December.

## 3. Regression Suite

Every check passed before the first measurement. A failure would have stopped the verification.

| Check | Result | Evidence |
|---|---|---|
| lms-arq deploy, seed and smoke test (15 paths) | 15 PASS, 0 failures | `docs/arqsoft/raw/38-lms-arq/2026-12-31-109e675/` |
| Saga #41 genre consolidation | COMPLETED and COMPENSATED | `docs/arqsoft/raw/stories/41/2026-12-31-109e675/` |
| Saga #42 membership closure | rejection, COMPLETED and COMPENSATED | `docs/arqsoft/raw/stories/42/2026-12-31-109e675/` |
| Saga #43 lost copy | COMPLETED and COMPENSATED | `docs/arqsoft/raw/stories/43/2026-12-31-109e675/` |
| Convergence (#39): lending while lms-books is stopped | copy `LENT` 15 s after the restart, available 1 s after the return | `docs/arqsoft/raw/39-messaging/2026-12-31-109e675/convergence.log` |
| Ordering (#39): 200 create-and-return pairs | no copy `LENT` without an active lending | `docs/arqsoft/raw/39-messaging/2026-12-31-109e675-ordering/` |
| `infra/contracts/arq-pacts.sh` and `can-i-deploy` | `local 0`, `verification 0`, `can-i-deploy 0` | `docs/arqsoft/raw/44-contracts/2026-12-31-109e675/run.txt` |
| Jenkins `lms-books-ci` and `lms-authnusers-ci` on `improve/p2` (`109e675`) | SUCCESS: compile, static analysis, quality gate, unit, mutation, contract tests, provider verification, `can-i-deploy`, image build, scan and run check | `docs/odsoft/improvements/raw/2026-12-31-109e675-ci/` |
| Cache consistency check (Fixer B): book update followed by reads through the gateway | the instance that served the `PATCH` returned the new version at once; the other instance returned the old version for some seconds, and both returned version 3 after 20 s | manual check, see §8 |

## 4. U1: QS-PERF-01 Peak Hold

Command: `SKIP_BUILD=1 OUT_DIR=…/arq-compare-arq-x2-improved/2026-12-31-109e675 RUNS=3 Y=400 READERS=100 performance/load/arq-compare/run.sh arq-x2`.

Hold at 1.5 × Y (120 s to 420 s after the warm-up), median (min to max) of 3 runs:

| Path | Baseline p95 ms | Baseline errors % | Improved p50 ms | Improved p95 ms | Improved p99 ms | Improved errors % |
|---|---|---|---|---|---|---|
| all | 6,948 (4,816–11,502) | 7.17 (4.22–7.40) | 7.0 (6.4–7.1) | 12,435 (12,022–13,048) | 18,383 (17,582–18,464) | 0.15 (0.14–0.29) |
| book_by_isbn | 69.9 (54.3–102.0) | 0.00 | 3.5 (3.2–3.6) | 15.1 (13.2–15.9) | 35.0 (27.7–37.9) | 0.00 |
| books_by_title | 70.0 (55.1–103.4) | 0.00 | 3.7 (3.4–3.8) | 16.1 (13.8–16.1) | 35.7 (28.7–38.4) | 0.00 |
| login | 18,174 (16,725–20,192) | 53.46 (32.71–55.76) | 11,827 (11,505–12,242) | 20,824 (20,326–21,396) | 26,588 (25,929–27,059) | 0.46 (0.40–1.72) |
| create_lending | 316.1 (264.2–431.7) | 0.83 (0.61–0.92) | 39.9 (35.7–41.2) | 112.3 (108.4–115.1) | 177.0 (158.9–227.3) | 0.59 (0.46–0.61) |
| return_lending | 167.7 (133.8–263.6) | 0.14 (0.11–0.16) | 14.0 (13.9–15.2) | 48.1 (41.1–48.7) | 85.2 (65.6–112.2) | 0.07 (0.06–0.07) |

| Measure | Baseline | Improved |
|---|---|---|
| Throughput in the hold (req/s) | 631.6 (587.5–659.7) | 609.0 (589.9–631.2) |
| Successful logins in the hold (requests × (1 − errors)) | about 11,600 | about 23,250 |
| Distinct lms-authnusers tasks per run (2 slots) | 10, 10, 10 | 2, 3, 2 |
| Mean CPU of lms-authnusers per container (max) | 131.7 % (685.5 %) | 166.6 % (748.6 %) |
| Total of the mean CPU over the services | 348.4 % | 353.1 % |

Evidence: `performance/results/arq-compare-arq-x2-improved/2026-12-31-109e675/summary.md`, `run-*/stats.csv`.

Verdict: **not met**. The change stops the replacement loop of lms-authnusers (one replacement in 3 runs, against 27). The error rate of all paths drops from 7.17 % to 0.15 %, and of login from 53.46 % to 0.46 %. The number of successful logins in the hold doubles. The p95 target is not met, because the login requests now wait in place of failing: the login p95 rises from 18.2 s to 20.8 s. The other hot paths improve: book reads p95 from 70 ms to 15–16 ms, `create_lending` from 316 ms to 112 ms. The residual cause is the CPU of the single host, as predicted by Fixer A: about 78 logins per second at 65 ms of BCrypt per login need about 5 cores, and the host has 12 cores for all services. A p95 ≤ 500 ms for login at this rate needs more CPU (a second host) or a lower hash cost, which ADR 0010 keeps as revisit conditions.

## 5. U2: QS-PERF-02 Reads under Writes

Commands: the U1 campaign (with writes) and `SKIP_BUILD=1 OUT_DIR=…/arq-compare-arq-x2-reads-improved/2026-12-31-109e675 RUNS=3 MIX=reads Y=400 READERS=100 performance/load/arq-compare/run.sh arq-x2`.

| Path | Baseline with writes p95 ms | Baseline reads only p95 ms | Baseline ratio | Improved with writes p95 ms | Improved reads only p95 ms | Improved ratio | Target |
|---|---|---|---|---|---|---|---|
| book_by_isbn | 69.9 (54.3–102.0) | 9.0 (8.5–9.7) | 7.8 × | 15.1 (13.2–15.9) | 5.8 (5.7–5.9) | 2.6 × | ≤ 1.25 × |
| books_by_title | 70.0 (55.1–103.4) | 9.2 (8.7–10.0) | 7.6 × | 16.1 (13.8–16.1) | 6.1 (5.9–6.2) | 2.6 × | ≤ 1.25 × |

| Measure | Reads-only baseline | Reads-only improved |
|---|---|---|
| Errors of the book reads | 0.00 % | 0.00 % |
| Throughput in the hold (req/s) | 599.6 | 599.4 |
| login p95 in the hold | 693.4 ms | 384.9 ms |
| Mean CPU of `books-db` | 9.5 % | 2.0 % |
| Distinct lms-authnusers tasks per run | 2, 2, 2 | 2, 2, 2 |

Evidence: `performance/results/arq-compare-arq-x2-reads-improved/2026-12-31-109e675/summary.md`.

Verdict: **not met**. The response cache of lms-books and the end of the restart bursts (U1 change) reduce the book-read p95 with writes by a factor of 4.6, and the ratio from 7.7 × to 2.6 ×. The book reads with writes (15 ms) are now faster than the reads-only baseline was (9 ms) by less than a factor of 2 (1.7 ×). The ratio stays above 1.25 ×. The book reads have no error in either campaign. The remaining difference is the CPU contention on one host: with writes, the login queue keeps lms-authnusers at up to 749 % CPU, and the lending paths add lendings-db, lendings-mongo and RabbitMQ load (`summary.md`, resource table). As planned in the improvement plan (§8), the item is reported with the measured improvement and the cause.

## 6. U3: QS-ELAST-01 Capacity Gain from Scaling

Command, for n = 1, 2, 3: `Y=400 SERVICE=lms-authnusers LOGIN_SHARE=0.25 OUT=…/arq-elasticity-improved/2026-12-31-109e675/run-n performance/resilience/arq-avail/elasticity.sh`.

Scaling rules:

| Run | Scale up 2 → 3 | Scale up 3 → 4 | Scale down 4 → 3 | Scale down 3 → 2 | Rows with 0 healthy | Rows with fewer healthy than configured | Distinct lms-authnusers tasks |
|---|---|---|---|---|---|---|---|
| Baseline 1–3 | 65–70 s | 64–69 s | 181–183 s | 187 s | 10, 4, 5 | 45, 52, 50 | 18, 18, 18 |
| Improved 1 | 67 s | 62 s | 188 s | 187 s | 0 | 15 | 5 |
| Improved 2 | 66 s | 72 s | 193 s | 187 s | 0 | 9 | 4 |
| Improved 3 | 66 s | 72 s | 185 s | 187 s | 0 | 8 | 4 |

Errors and p95 before and after the scale-up. "Before" is from 60 s after the start of the load to the first scale-up. "After" is from 60 s after the scale-up to 4 instances to the end of the peak hold. The window computation is in the verifier's analysis (`performance/resilience/arq-avail/elasticity_windows.py`; output for both campaigns in `performance/results/arq-elasticity-improved/2026-12-31-109e675/windows.txt`).

| Campaign | Run | Login errors, whole run | Errors of other paths | all p95 before | all errors before | login errors before | all p95 after | all errors after | login errors after |
|---|---|---|---|---|---|---|---|---|---|
| Baseline | 1 | 51.8 % | 1 of 168,233 | 6,827 ms | 6.85 % | 28.10 % | 10,001 ms | 18.75 % | 73.50 % |
| Baseline | 2 | 49.6 % | 0 of 161,056 | 3,617 ms | 7.00 % | 29.25 % | 10,003 ms | 20.74 % | 80.55 % |
| Baseline | 3 | 49.9 % | 0 of 162,581 | 6,879 ms | 5.86 % | 23.87 % | 10,002 ms | 19.85 % | 77.20 % |
| Improved | 1 | 46.2 % | 0 of 153,319 | 8,429 ms | 4.01 % | 16.89 % | 10,002 ms | 19.02 % | 73.68 % |
| Improved | 2 | 38.5 % | 1 of 156,506 | 8,067 ms | 2.23 % | 9.32 % | 10,002 ms | 15.49 % | 59.87 % |
| Improved | 3 | 38.0 % | 0 of 159,229 | 8,501 ms | 2.39 % | 10.08 % | 10,002 ms | 15.59 % | 60.08 % |

Evidence: `performance/results/arq-elasticity-improved/2026-12-31-109e675/run-{1,2,3}/` (`scale.log`, `replicas.csv`, `stats.csv`, `summary.md`, `raw.json.gz`).

Verdict: **not met**. The scaling rules are met in all runs. The health-check change removes the instance replacements almost completely (0 rows with no healthy instance, against 4–10), and the login errors of the whole run drop from about 50 % to 38–46 %. After the scale-up, however, the p95 stays at the 10 s request timeout and the errors are higher than before the scale-up, in both campaigns. The "before" window includes the ramp to the peak, so its load is lower. The comparison at equal load is the ODSOFT campaign ES-SCALE-01 (`docs/odsoft/improvements/verification.md` §4), which also shows no capacity gain. The cause: the host CPU is saturated during the hold. A third and a fourth instance of a CPU-bound service share the same 12 cores, so they add queues, not throughput. Errors in this workload are k6 timeouts at 10 s (`mix.js`), which the longer queues produce.

## 7. U6: QS-AVAIL-02 Rolling Update of lms-arq

Command, for n = 1, 2, 3, on the stack left by the elasticity runs: `Y=400 OUT=…/arq-rolling-update-improved/2026-12-31-109e675/run-n performance/resilience/arq-rolling/rolling-update.sh` (service `lms-lendings`, `normal` profile, 200 iterations per second).

| Run | Requests | Errors | Errors in the update phase | Longest interval without success | Update state | Update time |
|---|---|---|---|---|---|---|
| 1 | 108,001 | 0 (0.00 %) | 0 of 10,800 | 0.060 s | completed | 54 s |
| 2 | 108,001 | 6 (0.01 %) | 0 of 10,800 | 0.060 s | completed | 54 s |
| 3 | 108,001 | 13 (0.01 %) | 0 of 10,800 | 0.046 s | completed | 54 s |

The errors of runs 2 and 3 are `create_lending` errors in the phase before the update (6 of 1,188 and 13 of 1,168), not in the update phase. `tasks.txt` shows that both lms-lendings tasks were replaced by new tasks with the new specification.

Evidence: `performance/results/arq-rolling-update-improved/2026-12-31-109e675/run-{1,2,3}/summary.md`, `events.log`, `tasks.txt`, `gateway.log.gz`, `service.log.gz`.

Verdict: **met** in 3 of 3 runs (limits: 1 % errors, 5 s). The stimulus is a new task specification with the same image (Fixer C, option A), not a new image version. The replacement mechanics of Swarm are the same; the image pull is not exercised.

## 8. U7: CI Contract Gate

Jenkins reads `infra/jenkins/casc.yaml` from the main checkout, which does not yet contain the job `arqsoft-ci`. The verifier therefore created the job through the Jenkins API with the definition of `casc.yaml` on `improve/p2` (multibranch, `infra/ci/arqsoft/Jenkinsfile`), with one addition: a branch filter `improve/p2 demo/u7-*`, so that the job did not build the other branches of the repository.

| Build | Commit | Result | Stages | `run.txt` | Evidence |
|---|---|---|---|---|---|
| `arqsoft-ci/improve%2Fp2` #1 | `109e675` | SUCCESS | Verify (4 services), Contract gate, Deployable green | `local 0`, `verification 0`, `can-i-deploy 0` | `docs/arqsoft/raw/44-contracts/2026-12-31-109e675-u7-pass/` |
| `arqsoft-ci/demo%2Fu7-contract-break` #1 | `f592246` | FAILURE in Verify lms-lendings | Contract gate and Deployable skipped | not produced | `docs/arqsoft/raw/44-contracts/2026-12-31-f592246-u7-block/` |
| `arqsoft-ci/improve%2Fp2` #3 | `b9784b2` | SUCCESS | all green | `local 0`, `verification 0`, `can-i-deploy 0`; `Computer says yes` | `docs/arqsoft/raw/44-contracts/2027-01-01-b9784b2-u7-pass/` |
| `arqsoft-ci/demo%2Fu7-contract-break` #2 | `138b9f2` | FAILURE in Contract gate | Verify green, Deployable skipped | `local 1`, `verification 1`, `can-i-deploy 1`; `Actual map is missing the following keys: title`; `Computer says no` | `docs/arqsoft/raw/44-contracts/2027-01-01-138b9f2-u7-block/` |

The first block attempt failed for a reason outside the gate: `LendingServiceImplTest.ensureLendingNumberFollowsTheYearlySequence` started its existing lendings one and two days before today. On 1 January these lendings belong to the previous year, so the test expected `2027/3` and received `2027/1`. This is a defect of the test, not of the production code. The verifier corrected the fixture (`b9784b2`, the lendings start today), rebuilt the demonstration branch from `b9784b2` with `docs/arqsoft/demo/arq-contract-break.patch`, and repeated both builds. The demonstration branch was deleted afterwards. The ODSOFT jobs `lms-books-ci` and `lms-authnusers-ci` also built the demonstration branch and passed, because their gates do not include the ARQSOFT pacticipants (`U7-ci-contract-gate.md`, option C).

Verdict: **met**. A breaking change of the `CopyCreated` event passes `verify` (its unit test is updated by the patch) and is blocked only by the contract gate; the unchanged branch is deployable.

## 9. U8: ADR 0010

| Check (from `U8-adr-0010.md`) | Result |
|---|---|
| `docs/adr/0010-script-driven-elasticity-and-swarm-rolling-update.md` exists | Yes |
| Sections `Considered options`, `Measured evidence`, `Revisit when` | 3 of 3 |
| Revisit conditions for U1/U3 and U6 | Present |
| Cited evidence paths exist | All exist |
| `replicas.csv` counts cited by the ADR (10 45, 4 52, 5 50) | Reproduced |

Verdict: **met**. The verifier updated the ADR with the results of this verification (the "Not measured" row, the CPU reservation of lms-authnusers, and revisit conditions without a reference to the git-ignored plan file).

## 10. Other Scenarios

| Scenario | Baseline | Improved | Regression |
|---|---|---|---|
| `arq-x2`, hold at 0.2 × Y, all paths | p95 72.9 ms, 0.00 % | p95 70.2 ms, 0.00 % | No |
| `arq-x2`, hold at 0.2 × Y, login | p95 83.8 ms | p95 76.2 ms; p99 maximum 5,509 ms in one run | No (one tail value) |
| `arq-x2-reads`, hold at 1.5 × Y, all paths | p95 323.4 ms, 0.00 % | p95 152.2 ms, 0.00 % | No |
| Lending paths at 1.5 × Y | `create_lending` p95 316 ms, 0.83 % | 112 ms, 0.59 % | No |
| Sagas, convergence, ordering, contracts | passed | passed (§3) | No |
| Book read consistency across instances | read after write immediate (no cache) | the writing instance is consistent at once; another instance can return the previous version until the `BookUpdated` event arrives through the outbox (seconds; at most the 60 s TTL) | Accepted staleness, documented in `U2-read-path.md` §5 |

## 11. Threats to Validity

- One host. All measurements share 12 CPUs. The remaining shortfalls of U1, U2 and U3 are CPU-bound, and the results are valid for this host only.
- The rolling update uses a new task specification with the same image. An image pull is not measured.
- The elasticity "before" window contains the ramp to the peak. The conclusion about U3 is therefore supported by the equal-load comparison of ES-SCALE-01 (ODSOFT).
- The cache consistency check was a manual check with one book, not an automated test under load.
- One lms-authnusers replacement happened in run 2 of `arq-x2-improved`; the health check tolerates about 90 s of slow answers, not an unlimited delay.
- The runs of the verification and the baseline are separated by about one day; the host software was not changed in between (same Docker engine, same images of the infrastructure services).

## 12. Cycle Status

| Item | Cycle | Next action |
|---|---|---|
| U1, U2, U3 | 1 of 3 | Returned to Fixer A (U1, U3) and Fixer B (U2) with the numbers above. The measured residual cause is the CPU of one host; a further cycle on this host can only change the trade-off (for example a lower hash cost with an ADR, or CPU limits for lms-authnusers), not add capacity. |
| U6, U7, U8 | 1 of 3 | Passed; final improvement in `docs/arqsoft/add.md` §11 (iteration 7). |
