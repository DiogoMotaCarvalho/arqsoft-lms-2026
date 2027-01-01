# Verification of the P2 Improvements (ODSOFT)

This document records the independent measurement of U4 and U5 on the staging stack. Both items depend on the lms-authnusers change of Fixer A (commit `3029e1d`, merged into `improve/p2` at `109e675`): a health check that tolerates saturation (15 s timeout, 6 retries, 180 s start period) and a CPU reservation of 1.0 per instance. The BCrypt cost stays at 10. The ARQSOFT items are in `docs/arqsoft/improvements/verification.md`.

## 1. Summary of the Verdicts

| Item | Target | Before | After (median of 3 runs) | Verdict |
|---|---|---|---|---|
| U4 ES-LOAD-01 | p95 ≤ 500 ms and errors ≤ 1 % at the peak profile (Y = 140) | p95 10,613 ms, errors 12.6 %, 86.65 req/s | p95 11,239 ms, errors 0.00 %, 84.83 req/s | **Not met** (errors met, p95 not met) |
| U5 ES-SCALE-01 | median p95 and errors lower than ES-LOAD-01-improved and lower than the ES-SCALE-01 baseline | p95 13,586 ms, errors 12.57 % | p95 12,711 ms, errors 0.00 % | **Not met** (lower than the baseline, not lower than the run without scaling) |

## 2. Conditions

| Condition | Baseline (`ES-LOAD-01/2026-12-30-ed12566`, `ES-SCALE-01/2026-12-30-ed12566`) | Verification | Same |
|---|---|---|---|
| Host | stand-in host, 12 CPUs; stack `lms-staging` in `lms-p2-remote` | the same | Yes |
| k6 image | `grafana/k6:0.54.0@sha256:1f40432b…` | the same | Yes |
| Command | `RUNS=3 ENV_NAME=staging STACK=lms-staging Y=140 performance/run-campaign.sh <campaign> login peak <sha>`; `SCALE_SERVICE=lms-authnusers` for ES-SCALE-01 | the same, with the campaign names `ES-LOAD-01-improved` and `ES-SCALE-01-improved` and the SHA `109e675` | Yes |
| lms-authnusers image | `ghcr.io/diogomotacarvalho/lms-authnusers@sha256:dd09e99080fdd98d…` (built from `ed12566`) | the same digest | Yes |
| Stack file | `infra/stack/lms.yml` of the deployed pipeline commit | `infra/stack/lms.yml` of `109e675` (new health check and CPU reservation of lms-authnusers) | No: this is the change under test |
| Deploy | Jenkins pipeline of `main` (`infra/ci/deploy.sh staging <commit>`) | `infra/ci/deploy.sh staging ed12566… ` with `DEPLOY_SERVICE=lms-authnusers`, run by the verifier inside the Jenkins container with the Jenkins SSH access to `lms-remote` (`docs/odsoft/improvements/raw/2026-12-31-109e675-staging-deploy/`) | No (see difference 1) |
| lms-books image | `lms-books@sha256:c9e7a018…` | `lms-books@sha256:08dc23fc…` (tag `main`, the current pipeline image) | No (see difference 2) |
| Other containers on the local engine | `otel-collector` | `otel-collector` (`command.txt`) | Yes |
| Runs | 3, after a seed and a warm-up | 3, after a seed and a warm-up | Yes |

Differences:

1. `main` cannot change before this verification passes, so the staging stack was not deployed by the pipeline of `main`. The verifier deployed it from `improve/p2` with the existing deploy script and the pipeline images. The script verified that every instance runs the resolved digest and that both health endpoints are `UP`.
2. The `ed12566` tag of lms-books in the registry does not resolve to the digest of the baseline, so `deploy.sh` kept the fallback tag `main` for lms-books. The `login` workload sends no request to lms-books, so this difference does not affect the measured path. The stack of `109e675` also defines the services `lms-books-blue`, `lms-books-green` and `lms-books-canary` with 0 instances; they run no container.
3. The first attempt of both campaigns stopped after run 1, because `performance/compact-raw.sh` and `infra/ci/scale.sh` are stored without the executable bit and the linked worktree kept that mode. The verifier deleted the partial results, set the executable bit locally and repeated both campaigns. A sampler process of the stopped attempt continued to append `docker stats` rows to `ES-LOAD-01-improved/2026-12-31-109e675/run-1-stats.csv`. The verifier stopped it, kept the original file as `run-1-stats-unfiltered.csv.gz`, and filtered `run-1-stats.csv` to the time of run 1 with one row per timestamp and container. The k6 results are not affected; the extra sampler added one `docker stats` call every 5 s during run 1.
4. The free disk space was 24 GB, against 55 GB for the baseline. The limit of the script is 15 GB.
5. The verification ran on 31 December 2026 and 1 January 2027 between 23:21 and 00:40 UTC; the ES-SCALE-01-improved folder is therefore dated `2027-01-01`.

The regression suite (CI gates of lms-books and lms-authnusers on `improve/p2`) passed before the measurements: `docs/odsoft/improvements/raw/2026-12-31-109e675-ci/` (compile, static analysis, quality gate, unit tests, mutation tests with 78.71 % mutation coverage for lms-books, contract tests, provider verification, `can-i-deploy`, image build, scan and run check). Both jobs passed again on `b9784b2`.

## 3. U4: ES-LOAD-01 Peak

| Measure | Baseline median (min–max) | Improved median (min–max) |
|---|---|---|
| p50 | 4,873 ms (1,444–5,190) | 4,979 ms (4,969–5,020) |
| p95 | 10,613 ms (10,359–10,663) | 11,239 ms (11,232–11,417) |
| p99 | 12,153 ms (11,890–13,454) | 16,293 ms (16,292–16,399) |
| Throughput | 86.65 req/s (85.03–99.87) | 84.83 req/s (84.56–84.84) |
| Errors | 12.60 % (11.76–31.63) | 0.00 % (0.00–0.00) |
| Errors in the hold (120–420 s), runs 1–3 | 17.11 %, 46.02 %, 20.08 % | 0.00 %, 0.00 %, 0.00 % |
| Completed requests per second in the hold, runs 1–3 | 130.5, 167.6, 136.0 | 130.4, 129.9, 130.1 |
| Dropped iterations (k6, VU limit of 1,000), runs 1–3 | 25,472, 14,330, 24,255 | 25,614, 25,827, 25,622 |
| Distinct lms-authnusers tasks (2 slots), runs 1–3 | 12, 14, 12 | 2, 2, 2 |
| Mean CPU of lms-authnusers per sample, runs 1–3 | 323 %, 279 %, 329 % | 378 %, 335 %, 352 % |

Evidence: `performance/results/ES-LOAD-01-improved/2026-12-31-109e675/summary.md`, `run-*-summary.json`, `run-*-stats.csv`; hold windows in `performance/results/ES-SCALE-01-improved/2027-01-01-109e675/hold-windows.txt` (computed by `performance/hold_windows.py` for the four campaigns).

Verdict: **not met**. The change removes the task replacements (2 tasks per run, against 12–14) and all errors (12.6 % to 0 %). The p95 stays above 11 s. The host completes about 130 logins per second in the hold in both campaigns; the peak profile offers 210 per second. The difference waits in the queue, or is dropped by k6 when its 1,000 virtual users are busy. Fixer A predicted this limit: at 64.9 ms of BCrypt per login on one core, 210 logins per second need about 13.6 cores, and the host has 12 for all containers. A p95 ≤ 500 ms at this rate needs more CPU or a hash cost below the OWASP minimum, which was rejected.

## 4. U5: ES-SCALE-01 Measurement after Scaling

| Measure | ES-SCALE-01 baseline | ES-LOAD-01-improved (no scaling) | ES-SCALE-01-improved |
|---|---|---|---|
| p50 | 4,652 ms (3,844–4,920) | 4,979 ms (4,969–5,020) | 5,132 ms (5,088–5,136) |
| p95 | 13,586 ms (12,842–13,947) | 11,239 ms (11,232–11,417) | 12,711 ms (12,414–13,269) |
| p99 | 16,560 ms (16,056–16,620) | 16,293 ms (16,292–16,399) | 16,650 ms (16,543–16,981) |
| Throughput | 83.17 req/s (82.66–83.49) | 84.83 req/s (84.56–84.84) | 83.21 req/s (83.14–84.57) |
| Errors | 12.57 % (11.18–14.28) | 0.00 % | 0.00 % |
| Hold 240–420 s (after the scale-up to 4), p95, runs 1–3 | 15,105, 15,108, 14,381 ms | 13,501, 13,555, 13,551 ms | 13,773, 13,796, 13,836 ms |
| Hold 240–420 s, completed requests per second, runs 1–3 | 113.5, 115.8, 127.5 | 130.7, 129.7, 130.3 | 125.4, 126.3, 128.2 |
| Hold 240–420 s, errors, runs 1–3 | 12.61 %, 13.43 %, 16.58 % | 0.00 % | 0.00 % |
| Scale up 2 → 3, 3 → 4 | 67–69 s each | — | 68–75 s each |
| Scale down 4 → 3 | 185 s | — | 185 s |
| Distinct lms-authnusers tasks, runs 1–3 | 18, 19, 21 | 2, 2, 2 | 4, 5, 5 |

Evidence: `performance/results/ES-SCALE-01-improved/2027-01-01-109e675/summary.md`, `run-*-scale.log`, `run-*-stats.csv`, `hold-windows.txt`.

Verdict: **not met**. Against the ES-SCALE-01 baseline, the improved campaign has a lower p95 (12.7 s against 13.6 s) and no errors (against 12.6 %), because the new instances are no longer replaced (4–5 tasks per run for 4 slots, against 18–21). Against the same profile without scaling (ES-LOAD-01-improved), the scale-up gives no improvement: after the scale-up to 4 instances the p95 is 0.2–0.3 s higher and the completed rate 2–5 requests per second lower. The host CPU is saturated with two instances; the third and fourth instances share the same CPUs and add JVM start cost and scheduling overhead, not capacity.

## 5. Threats to Validity

- One host: the stand-in host runs the staging stack (inside `lms-p2-remote`), k6 and the CI containers on the same 12 CPUs. The result applies to this host only.
- The staging stack was deployed by the verifier, not by the pipeline of `main` (§2, difference 1). The deploy used the same script and the same image digest of lms-authnusers.
- k6 dropped about 25,000 iterations per run in both the baseline and the verification, so the offered load of the peak was not fully delivered in either campaign. The comparison is still at equal offered load.
- The first attempt and its stray sampler (§2, difference 3) affected only `run-1-stats.csv` of ES-LOAD-01-improved, which was filtered.

## 6. Cycle Status

| Item | Cycle | Next action |
|---|---|---|
| U4, U5 | 1 of 3 | Returned to Fixer A with the numbers above. The errors target of U4 is met and the replacement loop is removed. The remaining p95 shortfall of U4 and the missing gain of U5 are limited by the CPU of one host; a further cycle cannot add CPU on this host, and a BCrypt cost below 10 is excluded by the guard rails. Both items are therefore reported as not met with the measured improvement and the cause. |
