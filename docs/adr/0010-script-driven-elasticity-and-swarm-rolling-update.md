---
status: accepted
---

# Script-driven elasticity and Swarm rolling update for the lms-arq services

Every stateless service of the stack `lms-arq` (`infra/stack/arqsoft.yml`) runs with at least two instances. Changes in capacity and new versions are handled as follows:

| Concern | Mechanism | Parameters |
|---|---|---|
| Scale up (QS-ELAST-01) | `infra/ci/scale.sh` reads the live k6 output and calls `docker service scale` | p95 of all requests > 500 ms for 60 s; one instance at a time; at most 4 |
| Scale down (QS-ELAST-02) | Same script | Request rate < 0.5 × Y (200 req/s) for 180 s; one instance at a time; never below 2 |
| Rolling update (QS-AVAIL-02) | Swarm `update_config` in the `x-app-deploy` anchor | `parallelism: 1`, `order: start-first`, `monitor: 30s`, `failure_action: rollback` |
| Instance health | Docker health check in the `x-app-healthcheck` anchor | `/actuator/health` `UP`; `interval: 10s`, `timeout: 3s`, `retries: 3`, `start_period: 120s` |
| Instance health of lms-authnusers | Own health check (`infra/stack/arqsoft.yml`, `infra/stack/lms.yml`) | `interval: 15s`, `timeout: 15s`, `retries: 6`, `start_period: 180s` |

Only lms-authnusers reserves CPU: `cpus: "1.0"` and `memory: 512M` per instance. No service has a CPU limit. All instances share the 12 CPUs of the single host (ADR 0001).

## Drivers

- QS-ELAST-01, QS-ELAST-02 (`docs/arqsoft/quality-scenarios.md`).
- QS-AVAIL-01, QS-AVAIL-02: a surviving instance during a failure or an update.
- Single host (ADR 0001, ADR 0002) and parsimonious use of hardware (quality-scenarios §4).
- Swarm has no autoscaler.

## Considered options

### Scaling

- **Script-driven scaling on the k6 metrics (chosen).** Pros: the decision uses the response measure of the scenario (p95, request rate) directly; the script of #61 is reused unchanged; the rules are testable with recorded metrics (`SCALE_NOW`, `TICKS`). Cons: it depends on the k6 output, so it exists only during experiments; it is not a production autoscaler.
- **Fixed instance count, sized for the peak.** Pros: no control loop; no start-up cost during the peak. Cons: QS-ELAST-02 (release of resources) cannot be met; memory stays allocated at low load (about 500–600 MiB per two extra lms-authnusers instances, `availability-elasticity.md` §4.2).
- **Kubernetes with a Horizontal Pod Autoscaler on CPU.** Pros: a standard, permanent control loop. Cons: a second orchestrator on the single host, against ADR 0001 and the existing Swarm pipelines; a CPU metric is not the response measure of QS-ELAST-01; on one host it has the same CPU limit as Swarm.

### Rolling update

- **Swarm `start-first` with health checks and automatic rollback (chosen).** Pros: the old instance serves until the new one is healthy; a failed update rolls back without manual action; the same policy as the ODSOFT stacks (`docs/P2-ORCHESTRATION.md` §2, Rollback). Cons: two versions serve at the same time for a short period, so the API changes must be additive (ADR 0009); one extra instance per service during the update costs memory and CPU.
- **`stop-first`.** Pros: no two versions at once; no extra instance. Cons: one instance less during the update; with two instances, a failed start leaves one instance for the whole update.
- **Blue/green or canary behind Traefik for every service.** Pros: instant switch back; traffic share control. Cons: a second copy of the stack or a router per service; on one host the copy doubles memory. It is used only for lms-books in the ODSOFT stack (`docs/odsoft/rollout/blue-green.md`, `docs/odsoft/rollout/canary.md`).

### CPU allocation

- **No CPU reservations or limits (chosen for every service except lms-authnusers).** Pros: an idle service lends its CPU to a busy one, which maximizes the throughput of the whole host. Cons: no isolation; a CPU-bound service starves the health checks of its own instances and the CPU of its neighbours (D6.3, D6.8 in `docs/arqsoft/add.md` §7.2).
- **Per-service CPU reservations and limits (reservation without limit chosen for lms-authnusers in iteration 7).** Pros: each instance has guaranteed CPU, so a new instance adds real capacity up to the host limit, and health checks are not starved. Cons: CPU that a reservation holds is idle when its service is idle; the sum of reservations must fit in 12 CPUs, which caps the maximum instance count.

## Measured evidence

| Result | Value | Evidence |
|---|---|---|
| Scale-up decisions | 2 → 3 and 3 → 4 after 64–70 s above 500 ms, 3 of 3 runs | `performance/results/arq-elasticity/2026-12-31-f43cc68/run-{1,2,3}/scale.log` |
| Scale-down decisions | 4 → 3 and 3 → 2 after 181–187 s below 200 req/s; minimum 2 | Same folder, `scale.log`, `replicas.csv` |
| Resource release | Stack memory −520 to −650 MiB | Same folder, `stats.csv`; `availability-elasticity.md` §4.2 |
| Capacity gain from scaling | **None.** Login errors 49.6–51.8 % during the hold with up to 4 instances; p95 of all requests at about 10 s (request timeout) | Same folder, `summary.md`; `availability-elasticity.md` §4.3 |
| Healthy instances of lms-authnusers | Below the configured count in 45, 52 and 50 of about 139 samples; 0 healthy in 10, 4 and 5 samples (runs 1, 2, 3) | Same folder, `replicas.csv` (count of rows with `healthy < configured` and `healthy = 0`) |
| Calibration without scaling | `LOGIN_SHARE=0.15`: p95 ≤ 144 ms, no decision | `performance/results/arq-elasticity-login15/2026-12-31-08b48c2/` |
| Instance loss (QS-AVAIL-01) | Errors ≤ 0.012 %, longest gap ≤ 0.078 s, 2 of 2 healthy after 16–17 s | `performance/results/arq-avail-kill-lendings/2026-12-31-1b3651e/` |
| Rolling update of lms-arq (QS-AVAIL-02) | Rolling update of lms-lendings under 0.5 × Y, 3 of 3 runs: errors 0.00–0.01 %, none in the update phase; longest interval without success 0.046–0.060 s; update completed after 54 s | `performance/results/arq-rolling-update-improved/2026-12-31-109e675/run-{1,2,3}/summary.md` |
| Tolerant health check and CPU reservation of lms-authnusers (iteration 7) | 0 rows with no healthy instance (against 4–10); 4–5 distinct tasks per run (against 18); login errors of the whole run 38.0–46.2 % (against 49.6–51.8 %); after the scale-up, p95 still at the 10 s timeout | `performance/results/arq-elasticity-improved/2026-12-31-109e675/run-{1,2,3}/`, `windows.txt`; `docs/arqsoft/improvements/verification.md` §6 |

On one host, the scaling rules work, but scaling a CPU-bound service (BCrypt in `POST /api/public/login`) adds no capacity: under CPU saturation the 3 s health check fails, Swarm replaces instances, and each new instance spends its start period competing for the same CPUs.

## Consequences

- QS-ELAST-01 and QS-ELAST-02 are met as rules. The capacity part of QS-ELAST-01 is not met on one host.
- Failures stay inside the saturated service: other paths have at most 1 error in about 160,000 requests during the elasticity runs.
- Every API change must be additive while two versions serve during a rolling update (ADR 0009).

## Residual risks

- The scaling script runs only with k6; production has no automatic scaling.
- The health check confuses "busy" with "dead". It restarts busy instances and makes saturation worse.
- No CPU isolation between services (R5, R6, R10 in `docs/arqsoft/add.md` §10).
- The rolling-update experiment uses a new task specification with the same image; an image pull is not measured.

## Revisit when

- The re-measured elasticity campaign of iteration 7 (`performance/results/arq-elasticity-improved/2026-12-31-109e675/`) shows that the tolerant health check removes the restarts but does not improve p95 or login errors after the scale-up. The capacity part of QS-ELAST-01 therefore stays recorded as a limit of the single host. Revisit the CPU allocation (limits for lms-authnusers) or the password hash cost only with a new measurement; a change of the hash cost needs its own ADR and must keep BCrypt cost ≥ 10 (OWASP).
- A rolling update of `lms-arq` gives more than 1 % errors or a gap without success of more than 5 s (measured in iteration 7: 0.01 % and 0.060 s). Revisit `order: start-first` and `monitor: 30s` then.
- The maximum of 4 instances exceeds the CPU that reservations can guarantee on 12 CPUs.
- A second host becomes available (ADR 0002): scaling then adds hardware, and the placement constraints and the maximum instance count must be revised.
- A permanent production autoscaler is required: replace the k6-driven script with a metric source that exists outside experiments.

## Where it applies

`infra/stack/arqsoft.yml` (`x-app-healthcheck`, `x-app-deploy`), `infra/ci/scale.sh`, `performance/resilience/arq-avail/elasticity.sh`, `performance/resilience/arq-rolling/rolling-update.sh`. Related: `docs/arqsoft/add.md` §6.1, §7.2 (D6.6, D6.7, D6.8), §11 (D7.1, D7.2); `docs/arqsoft/availability-elasticity.md` §4.
