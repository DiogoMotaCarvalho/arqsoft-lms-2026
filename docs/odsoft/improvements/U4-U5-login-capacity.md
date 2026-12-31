# U4 and U5: Login Capacity in Staging (ODSOFT)

| Item | Scenario | Measured before | Target |
|---|---|---|---|
| U4 | ES-LOAD-01, login peak in staging (Y = 140, hold at 210 requests per second) | p95 10,613 ms, 12.6 % errors, 86.65 requests per second (`performance/results/ES-LOAD-01/2026-12-30-ed12566/summary.md`) | p95 ≤ 500 ms, errors ≤ 1 % at the peak profile |
| U5 | ES-SCALE-01, measurement after the scale-up of lms-authnusers | p95 13,586 ms after the scale-up against 10,613 ms without it, no improvement (`performance/results/ES-SCALE-01/2026-12-30-ed12566/summary.md`) | measurable improvement after the scale-up |

The cause, the alternatives and the change are the same as for U1 and U3. See `docs/arqsoft/improvements/U1-U3-login-capacity.md` §1 to §3.

## 1. Cause

- BCrypt cost 10 takes 64.9 ms for each verification on one core (local probe, `spring-security-crypto` 6.5.5, JDK 21).
- The `docker stats` samples show that Swarm replaces lms-authnusers tasks during the runs. The shared health check has `timeout: 3s` and `retries: 3`, and the CPU is saturated.

| Campaign | Slots | Distinct task names (run-1, run-2, run-3) |
|---|---|---|
| `ES-LOAD-01/2026-12-30-ed12566/run-*-stats.csv` | 2 | 12, 14, 12 |
| `ES-SCALE-01/2026-12-30-ed12566/run-*-stats.csv` | 2 to 4 | 18, 19, 21 |

ES-SCALE-01 has more replacements than ES-LOAD-01. The new instances start a JVM on a saturated host, fail the health check, and are replaced. This is why the scale-up makes the p95 worse.

## 2. Decision and Change

The decision is alternative A of the ARQSOFT document. Commit `3029e1d` changes only the `lms-authnusers` block of `infra/stack/lms.yml` (and of `infra/stack/arqsoft.yml`):

- own health check: `wget -T 15`, `interval: 15s`, `timeout: 15s`, `retries: 6`, `start_period: 180s`;
- `deploy`: `*app-deploy` plus `resources.reservations` `cpus: "1.0"` and `memory: 512M`.

The BCrypt cost stays at 10 (OWASP minimum for bcrypt). The k6 scripts do not change.

## 3. Expected Effect

| Item | Expected effect |
|---|---|
| U5 | No task replacement after the scale-up. The new instances serve requests, so the p95 and the errors after the scale-up are lower than before the scale-up and lower than in `ES-SCALE-01/2026-12-30-ed12566/`. |
| U4 | Fewer errors because no task is replaced. The p95 target is **probably not reachable** on this host. |

Capacity limit for U4: the hold is 1.5 × 140 = 210 logins per second. At 64.9 ms each, this needs about 13.6 cores for the hashing only. The host has 12 CPUs, shared with the other services and with k6. Therefore p95 ≤ 500 ms at 210 logins per second requires more hosts or a BCrypt cost below the OWASP minimum. A lower cost was rejected (see the ARQSOFT document, alternative B). If U4 fails, the verifier must report it as not met, with the measured improvement and this cause.

## 4. Risks

The risks are the same as in the ARQSOFT document §6: a hung task is detected after about 90 s, and 4 instances reserve 4 of the 12 CPUs.

## 5. How to Verify

Prerequisites: staging deployed from this branch by the lms-authnusers pipeline (`infra/ci/deploy.sh` uses `infra/stack/lms.yml`); the `stand-in-host` lock; no other stack under load.

```sh
RUNS=3 ENV_NAME=staging STACK=lms-staging Y=140 performance/run-campaign.sh ES-LOAD-01-improved login peak <deployed-sha>
RUNS=3 ENV_NAME=staging STACK=lms-staging SCALE_SERVICE=lms-authnusers Y=140 performance/run-campaign.sh ES-SCALE-01-improved login peak <deployed-sha>

# Replacement check for each run: the number must be the number of slots (2 for ES-LOAD-01, at most 4 for ES-SCALE-01)
grep authnusers performance/results/<campaign>/<date>-<sha>/run-<n>-stats.csv | cut -d, -f2 | sort -u | wc -l
```

| Item | Pass criteria |
|---|---|
| U4 | `summary.md` median of 3 runs: p95 ≤ 500 ms and errors ≤ 1 %. |
| U5 | `run-*-scale.log` shows the scale-up, **and** the median p95 and errors of ES-SCALE-01-improved are lower than those of ES-LOAD-01-improved (same profile without the scale-up) and lower than those of `ES-SCALE-01/2026-12-30-ed12566/`. |
