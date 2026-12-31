# U6 — Rolling update experiment for lms-arq (QS-AVAIL-02)

## Gap

Gap G1 of `docs/arqsoft/traceability.md`: QS-AVAIL-02 (rolling update of one service under normal load; error rate ≤ 1 %, no interval longer than 5 s without a successful response) has no lms-arq measurement. Commit `9c917dd` cites only the ODSOFT rolling update campaign (`performance/results/continuity-ES-CONT-*-books/`), which runs on the ODSOFT staging stack and not on `lms-arq`.

## Cause (probe)

A short static probe (no load, no stack change) confirmed:

| Check | Result |
|---|---|
| Scripts under `performance/resilience/arq-avail/` | `kill-instance.sh`, `stop-books.sh`, `elasticity.sh`; none issues `docker service update` |
| `docker service ls` on this machine | no `lms-arq` service deployed; a run needs a deploy, which is left to the verifier |
| `infra/stack/arqsoft.yml` `x-app-deploy` | `parallelism: 1`, `order: start-first`, `monitor: 30s`, `failure_action: rollback`; health check `start_period: 120s` |
| Spring Boot version (`services/lms-lendings/pom.xml`) | 4.2.1; graceful shutdown is the default, so an instance finishes in-flight requests on SIGTERM |

The cause of G1 is therefore a missing experiment, not a known defect of the update configuration.

## Alternatives

| Option | Pros | Cons |
|---|---|---|
| A. New script that forces a new task revision with `docker service update --env-add LMS_REVISION=<timestamp>` under the `arq-avail` load (chosen) | Same workload, `gaps.py` and guards as QS-AVAIL-01/03, so results are comparable; does not need a registry push; Swarm applies `update_config` exactly as for an image change | Stimulus is a new task specification with the same image, not a new image version |
| B. Build and push a second image tag and run `docker service update --image` | Stimulus identical to the scenario text | Needs a build and a registry push per run; longer and more fragile on a shared machine; the replacement mechanics in Swarm are the same as in A |
| C. Change `update_config` first (for example `delay`, longer `monitor`) | Could reduce risk before measurement | No evidence of a defect; a change without a baseline cannot be validated |

Decision: A. QS-AVAIL-02 measures how requests are served while instances are replaced one at a time. Swarm replaces tasks in the same way for any change of the task specification, so A exercises the same response with a shorter and safer procedure. Option C is rejected until a run shows a violation.

## Change

| Commit | Change |
|---|---|
| `5de6106` | `performance/resilience/arq-rolling/rolling-update.sh`: reuses `performance/resilience/arq-avail/lib.sh` (disk guard ≥ 15 GB, shared lock, hard deadline, bounded `docker service logs`) and `gaps.py`. It runs the `normal` profile of `mix.js`, waits 60 s, forces the update of `SERVICE` (default `lms-lendings`), polls `UpdateStatus.State` up to `UPDATE_LIMIT_SECONDS` (420 s) and keeps the load for the rest of `LOAD_SECONDS`. Phases `before`, `update`, `after` are written to `events.log`. Output: `performance/results/arq-rolling-update-improved/<date>-<sha>/`. |

`infra/stack/arqsoft.yml` is unchanged (decision C above).

## Expected effect

With `start-first`, the new task must be healthy before the old one stops, so the instance count never drops below two. Graceful shutdown lets the old instance finish its requests. Expected: error rate ≤ 1 % and longest interval without success ≤ 5 s.

## Risks

| Risk | Mitigation or follow-up |
|---|---|
| Default `stop_grace_period` (10 s) is shorter than the Spring default shutdown phase timeout (30 s); long requests can be cut | Only if the run shows errors at the stop of old tasks: add `stop_grace_period: 30s` to `x-app-deploy` services (outside the scope of this fixer; orchestrator decision) |
| Gateway keep-alive connections through the Swarm VIP to a stopped task can fail | Visible in `gateway.log`; follow-up would be a gateway retry on idempotent GETs (lms-gateway code, outside this scope) |
| Same image: an image pull is not exercised | Accepted; pull happens before task start and does not affect running instances under `start-first` |
| lms-books or lms-authnusers as `SERVICE` | Their `update_config` is shared through `x-app-deploy`; no change is proposed for them |

No code was changed, so no unit tests apply. No run was made: the stack is not deployed and the rules forbid a deploy by this fixer.

## How to verify

Deploy `lms-arq` with two instances (as in `docs/arqsoft/availability-elasticity.md`), then run three times:

```sh
Y=400 OUT=performance/results/arq-rolling-update-improved/<date>-<sha>/run-<n> \
  performance/resilience/arq-rolling/rolling-update.sh
```

Optionally repeat with `SERVICE=lms-books`. Pass criteria (plan §1, QS-AVAIL-02), per run in `summary.md`:

- `Overall error rate: … met` (≤ 1 %);
- row `all paths` of the gap table: longest interval without success ≤ 5 s (`met`);
- `update state completed` (not `rollback_completed` or `paused`) within 420 s.
