# Load campaigns in staging

Campaigns ES-LOAD-01, ES-SCALE-01 and ES-SCALE-02 of the measurement protocol (`docs/odsoft/protocol/README.md`, version 1.1). Rubric items 3.4 and 3.5.

All numbers come from `tables.md`, which `performance/report.sh` generates from the raw results in `performance/results/`. No table is written by hand.

## 1. Status

| Campaign | Status | Raw results |
|---|---|---|
| Y-STEP-books, Y-STEP-login | Not yet run | – |
| ES-LOAD-01 | Not yet run | – |
| ES-SCALE-01, ES-SCALE-02 | Not yet run | – |

## 2. Method

```mermaid
sequenceDiagram
  participant R as run-campaign.sh
  participant K as k6 (pinned image)
  participant S as scale.sh
  participant D as Docker Swarm
  R->>D: reset service to 2 instances
  R->>K: start run N (peak profile)
  R->>S: start with the live k6 JSON
  loop every 10 s
    S->>S: p95 and rate of the last 60 s
    S->>D: scale +1, -1 or keep
  end
  R->>D: docker stats every 5 s
  K-->>R: summary and raw JSON
  R->>S: stop
```

1. Y is the median capacity knee over 3 step runs (`performance/knee.sh`).
2. ES-LOAD-01 runs the peak profile 3 times with 2 fixed instances.
3. ES-SCALE-01 runs the same profile 3 times with `SCALE_SERVICE=lms-books`. The comparison of its p95 during the peak hold with ES-LOAD-01 is the new measurement after scaling.
4. ES-SCALE-02 uses the fall of the same runs: the decision log shows the removal of an instance, and the CPU and memory per minute show the release of resources.

## 3. Results

Pending the campaigns. See `tables.md`.

## 4. Adverse effects

| Effect | Cause | Mitigation in this setup |
|---|---|---|
| Reaction time | The rule needs 60 s above 500 ms, the evaluation runs every 10 s and a new Spring Boot instance needs its start time plus the health checks before it receives requests. | The rise of the peak profile lasts 2 min, so the first scale-up falls inside the 5 min hold. The measured delay is read from the decision log and the timeline. |
| Oscillation | Scaling up lowers p95, and a low rate can follow a short dip. | Separate rules with different periods (60 s up, 180 s down), a down rule based on the rate and not on latency, and a restart of both timers after each change. |
| Shared machine | k6, the databases, RabbitMQ and every instance share the CPU and memory of one host. An extra instance competes with the others and with the load generator. | A maximum of 4 instances. Results are compared only with each other. |
| Cold instances | A new instance serves its first requests with a cold JIT and empty caches. | Visible as a short p95 rise after each scale-up in the timeline. |
| Slow scale-down | 180 s per step means that one step down fits in the 5 min fall. | Accepted: removing capacity too early is the larger risk. |
