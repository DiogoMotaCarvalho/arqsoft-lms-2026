# U1 and U3: Login Capacity of lms-authnusers (ARQSOFT)

| Item | Scenario | Measured before | Target |
|---|---|---|---|
| U1 | QS-PERF-01, peak hold of `lms-arq` ×2 at 1.5 × Y | p95 6,948 ms, 7.17 % errors; login p95 18,174 ms, 53.46 % errors (`performance/results/arq-compare-arq-x2/2026-12-30-d4e4fb2/summary.md`) | p95 ≤ 500 ms, errors ≤ 1 % on the hot paths |
| U3 | QS-ELAST-01, capacity gain from scaling lms-authnusers | scaling rules met, login errors ≈ 50 % at peak with 4 instances (`performance/results/arq-elasticity/2026-12-31-f43cc68/`) | rules met **and** p95 and errors improve after the scale-up |

The same cause and the same change apply to U4 and U5 (ODSOFT). See `docs/odsoft/improvements/U4-U5-login-capacity.md`.

## 1. Cause

`POST /api/public/login` verifies a BCrypt hash. `SecurityConfig.passwordEncoder()` uses `new BCryptPasswordEncoder()`, which has cost 10.

A local probe measured the cost of one verification. The probe used `spring-security-crypto` 6.5.5 on JDK 21 and ran 20 verifications after 3 warm-up verifications. It did not use the stack.

| BCrypt cost | Time per verification, one core |
|---|---|
| 10 (current) | 64.9 ms |
| 12 | 261.1 ms |

One core can therefore do about 15 logins per second. In the `arq-x2` hold, 24,971 logins in 300 s are about 83 logins per second, so the logins need about 5.4 cores. All stacks share one host with 12 CPUs (`docker info`: `NCPU 12`).

When the CPU is saturated, `GET /actuator/health` waits behind the hashing requests. The shared health check (`x-app-healthcheck`) has `timeout: 3s` and `retries: 3`. After about 30 s of slow answers, the instance is `unhealthy` and Swarm replaces the task. A new JVM then uses CPU to start, and it gets no traffic until it is healthy. The `docker stats` samples show the replaced tasks. The table counts the distinct lms-authnusers task names in each run.

| Campaign (run-1 to run-3) | Slots | Distinct task names |
|---|---|---|
| `arq-compare-arq-x2/2026-12-30-d4e4fb2/run-*/stats.csv` | 2 | 10, 10, 10 |
| `arq-elasticity/2026-12-31-f43cc68/run-*/stats.csv` | 2 to 4 | 18, 18, 18 |

The scale-up therefore adds tasks that are replaced, not capacity. This also explains the 53 % login errors: requests to a task that is being replaced fail.

## 2. Alternatives

| Alternative | Advantages | Disadvantages | Decision |
|---|---|---|---|
| A. Health check of lms-authnusers that tolerates saturation (timeout 15 s, interval 15 s, 6 retries, start period 180 s), and a CPU reservation of 1.0 for each instance | Removes the replacement loop, which is the cause of most errors. Does not change security or the stimulus. Swarm places a new instance only where 1 CPU is free. | Does not add CPU to the host. A task that really hangs is detected after about 90 s instead of about 30 s. | **Chosen** |
| B. Lower the BCrypt cost to 8 or 9 | About 2 to 4 times more logins for each core | Below the OWASP Password Storage Cheat Sheet minimum (work factor 10 or more for bcrypt). This trades security for a load test result. | Rejected. No ADR is necessary because the cost is not changed. |
| C. Move actuator to a separate management port (`management.server.port`) | The health check gets its own connector and thread pool | The published port maps only 8080. `infra/ci/deploy.sh`, `infra/ci/smoke.sh` and `infra/stack/deploy-test.sh` call `/actuator/health` on the published port, so the CI gates would fail. Those files belong to other work. The CPU is still shared, so the benefit is small. | Rejected |
| D. CPU limits (`resources.limits.cpus`) for each instance | Scaling would add a fixed CPU share for each instance | With 2 instances, a limit lowers the capacity at the peak (U1, U4). The host has 12 CPUs, so the sum of the limits at 4 instances would still compete with the other services. | Rejected. The reservation gives placement guarantees without a cap. |
| E. Reuse of tokens by the k6 clients | Fewer hashing requests | Changes the stimulus of QS-PERF-01 and ES-LOAD-01, which measure the login itself | Rejected |

## 3. Decision

Alternative A. The quality scenarios measure the response of the login path under a peak. The largest part of the measured errors comes from tasks that Swarm replaces, not from the hashing time. If the replacements stop, the available CPU serves logins, and a scale-up adds running instances instead of starting JVMs. The BCrypt cost stays at 10. Security does not change, so no ADR was added.

## 4. Change

| Commit | Files | Change |
|---|---|---|
| `3029e1d` | `infra/stack/arqsoft.yml`, `infra/stack/lms.yml` (service `lms-authnusers` only) | Own health check: `wget -T 15`, `interval: 15s`, `timeout: 15s`, `retries: 6`, `start_period: 180s`. `deploy` merges `*app-deploy` and adds `resources.reservations` `cpus: "1.0"`, `memory: 512M`. |

There is no code change, so there is no new unit test. `docker stack config` renders both files (for `lms.yml` with `infra/stack/env/staging.env` and dummy image and replica values). The rendered service has `timeout: 15s`, `retries: 6`, `start_period: 3m0s` and `cpus: "1.0"`.

## 5. Expected Effect

| Item | Expected effect |
|---|---|
| U1 | No lms-authnusers task is replaced during the hold. The login errors drop from about 53 % to near 0 %. The login p95 stays high (seconds) while the CPU is saturated, but the other hot paths keep their p95. |
| U3 | No replacement after the scale-up, so the p95 and the errors after the scale-up are lower than in `arq-elasticity/2026-12-31-f43cc68/`. |

Limit: the host has 12 CPUs. At about 83 logins per second, login alone needs about 5.4 cores. The other services also need CPU. A login p95 ≤ 500 ms at the hold is therefore not certain on this host. If it is not met, the verifier must report the residual cause (CPU of one host), not an instability.

## 6. Risks

- A task that really hangs stays in service for up to about 90 s (6 × 15 s) before it is replaced.
- With 4 instances, the reservations take 4 of the 12 CPUs. Swarm cannot place a fifth instance if less than 1 CPU is unreserved. `scale.sh` has a maximum of 4.
- A rolling update waits longer for a slow instance because the start period is 180 s. The health check still reports `healthy` at the first success, so a normal start is not slower.

## 7. How to Verify

Prerequisites: the `stand-in-host` lock; no other stack under load; `lms-arq` redeployed from this branch (the `arq-compare/run.sh` script removes and deploys the stack).

```sh
# U1: QS-PERF-01, 3 runs, peak hold at 1.5 × Y
OUT_DIR=performance/results/arq-compare-arq-x2-improved/<date>-<sha> Y=400 RUNS=3 performance/load/arq-compare/run.sh arq-x2

# U3: QS-ELAST-01, 3 runs
for n in 1 2 3; do
  Y=400 SERVICE=lms-authnusers LOGIN_SHARE=0.25 OUT=performance/results/arq-elasticity-improved/<date>-<sha>/run-$n performance/resilience/arq-avail/elasticity.sh
done

# Replacement check for each run: the number must be the number of slots (2 for U1, at most 4 for U3)
grep authnusers <run-dir>/stats.csv | cut -d, -f2 | sort -u | wc -l
```

| Item | Pass criteria |
|---|---|
| U1 | Hold at 1.5 × Y in `summary.md`: p95 ≤ 500 ms and errors ≤ 1 % on the hot paths (median of 3 runs). |
| U3 | `scale.log` shows the scale-up and the scale-down by the rules, **and** the p95 and the errors after the scale-up are lower than before the scale-up and lower than in `arq-elasticity/2026-12-31-f43cc68/`. |
