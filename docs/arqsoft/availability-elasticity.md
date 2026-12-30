# Availability and Elasticity Experiments (lms-arq)

This document records the availability and elasticity experiments of the `lms-arq` stack (issue #46, rubric criteria ASR-AVAIL and ASR-ELAST). It states the method, the conditions and the limits of each experiment, and it gives the observations and their architectural interpretation. The quality scenarios are defined in `quality-scenarios.md` §2.2 and §2.3.

Status: method defined; runs pending (§6).

## 1. Common Method

| Item | Value |
|---|---|
| Stack | `lms-arq` (`infra/stack/arqsoft.yml`), deployed with `services/lms-gateway/scripts/arq-stack.sh deploy`, two instances of every application service |
| Entry point | `lms-gateway` on port `ARQ_PORT` (default 8100) |
| Load generator | `grafana/k6:0.54.0` pinned by digest (`performance/resilience/arq-avail/lib.sh`), host network, same host as the stack |
| Workload | `performance/load/arq-avail/mix.js`: 40% `GET /api/books/{isbn}`, 30% `GET /api/books?title=`, 20% `GET /api/lendings/2024/1`, 10% `POST /api/lendings` for readers registered in the setup |
| Success | HTTP 200 for reads; 201, or 403 with a business body, for lending creation; every request has a 10 s timeout |
| Y | Capacity knee of the monolith (`mono-x1-knee` of #45, quality-scenarios §1.2); passed as the environment variable `Y` |
| Normal load | Constant arrival rate of 0.5 × Y (`PROFILE=normal`) |
| Peak profile | 0.2 × Y → 1.5 × Y in 2 min, hold 5 min, → 0.2 × Y in 30 s, hold 5 min (`PROFILE=peak`, same stages as `performance/load/lib.js`) |
| Resource sampling | `docker stats` of every `lms-arq_` container every 5 s (`stats.csv`) |
| Results | `performance/results/<campaign>/<YYYY-MM-DD>-<short-sha>/`; k6 raw output kept as `raw.json.gz` only |
| Disk guard | Each script aborts when less than 15 GB are free |
| Host | The stand-in host, under the `stand-in-host` lock; no other campaign runs at the same time |

### 1.1 Measures

`performance/resilience/arq-avail/gaps.py` reads the k6 raw output and the event log of a run. It reports:

- the error rate per path and per phase (before, outage, recovery), split by the `phase` marks of `events.log`;
- the overall error rate, and the error rate of a selected set of unrelated paths, against the 1% limit;
- the longest interval without a successful response, over all paths and over the unrelated paths, against the 5 s limit. The interval is measured between consecutive successful samples of the load phase, including the start and the end of the load.

The recovery time is the time from the fault to the moment when the configured number of instances is running with Docker health status `healthy`. The script polls once per second.

## 2. QS-AVAIL-01: Loss of One lms-lendings Instance

Script: `performance/resilience/arq-avail/kill-instance.sh`. Campaign: `arq-avail-kill-lendings`.

| Phase | Duration | Action |
|---|---|---|
| Before | 60 s after the first load sample | Normal load |
| Outage | From the fault to full health | `docker kill` of one healthy `lms-lendings` container; Swarm restart policy replaces it |
| Recovery | Until 180 s after the fault | Normal load |

Limits: error rate ≤ 1% over the experiment; no interval longer than 5 s without success; full healthy count within 60 s.

Results: pending.

## 3. QS-AVAIL-03: lms-books Unavailable

Script: `performance/resilience/arq-avail/stop-books.sh`. Campaign: `arq-avail-stop-books`. The script reuses the convergence check of #39 (`services/lms-gateway/scripts/convergence.sh`) with an outage hold of 60 s (`OUTAGE_HOLD_SECONDS`).

| Phase | Action |
|---|---|
| Before | 60 s of normal load |
| Outage | `lms-books` scaled to 0; one lending is created through the gateway; the outage is held for 60 s |
| Recovery | `lms-books` scaled back; the check waits until the copy of the lent book reaches the `LENT` status, then returns the lending and waits for the copy to become available again |

Unrelated paths: `lending_by_number`, `create_lending`. Book paths are expected to fail during the outage; their error rate is reported but not judged.

Limits: error rate of the unrelated paths ≤ 1%; every pending saga step completes after the restart without manual action (convergence exit code 0); no lost or duplicated effect (lent copy count returns to its initial value).

Results: pending.

## 4. Elasticity (QS-ELAST-01, QS-ELAST-02)

Script: `performance/resilience/arq-avail/elasticity.sh`. Campaign: `arq-elasticity`. The script runs `infra/ci/scale.sh` of #61 unchanged, with `STACK=lms-arq`, on the live k6 output.

| Parameter | Value |
|---|---|
| Scaled service | `lms-books` (70% of the requests of the mix) |
| Scale up | p95 > 500 ms for 60 s, one instance at a time, at most 4 |
| Scale down | Rate < 0.5 × Y for 180 s, one instance at a time, never below 2 |
| Decision interval | 10 s, over a 60 s window |
| Evidence | `scale.log` (decisions), `replicas.csv` (configured and healthy instances every 5 s), `stats.csv` (CPU and memory per container), `summary.md` (30 s timeline of rate, p95 and errors) |

Limits: scale-up after p95 > 500 ms for 1 min; scale-down after 3 min below 0.5 × Y; never below two instances; CPU and memory of the stack decrease measurably after the scale-down.

Results: pending.

## 5. Interpretation

Pending. The interpretation compares failure propagation with the monolith database stop of #34 (`assessment.md`), and it considers the fixed infrastructure overhead of `lms-arq` (gateway, RabbitMQ, one database per service, MongoDB) against the elastic part.

## 6. Run Commands

Prerequisites: the `stand-in-host` lock; `lms-arq` deployed at the commit under test; no other stack under load.

```sh
Y=<knee of mono-x1 of #45> performance/resilience/arq-avail/kill-instance.sh
Y=<knee of mono-x1 of #45> performance/resilience/arq-avail/stop-books.sh
Y=<knee of mono-x1 of #45> performance/resilience/arq-avail/elasticity.sh
```
