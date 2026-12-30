# Load campaigns in staging

Campaigns ES-LOAD-01, ES-SCALE-01 and ES-SCALE-02 of the measurement protocol (`docs/odsoft/protocol/README.md`, version 1.1). Rubric items 3.4 and 3.5.

All numbers come from `tables.md`, which `performance/report.sh` generates from the raw results in `performance/results/`. No table is written by hand.

## 1. Status

| Campaign | Status | Raw results |
|---|---|---|
| Y-STEP-books | Done; no knee below the generator limit of 6,000 req/s | `performance/results/Y-STEP-books/` |
| Y-STEP-login | Done; Y = 120 req/s, provisional (runs 2 and 3 disturbed) | `performance/results/Y-STEP-login/` |
| ES-LOAD-01 | Not yet run (login workload, Y = 120) | – |
| ES-SCALE-01, ES-SCALE-02 | Not yet run (login workload, `SCALE_SERVICE=lms-authnusers`) | – |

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
3. ES-SCALE-01 runs the same profile 3 times with `SCALE_SERVICE=lms-authnusers`. The comparison of its p95 during the peak hold with ES-LOAD-01 is the new measurement after scaling.
4. ES-SCALE-02 uses the fall of the same runs: the decision log shows the removal of an instance, and the CPU and memory per minute show the release of resources.

## 3. Results

### 3.1 Capacity knee Y

See protocol section 10 and the generated `tables.md`.

| Workload | Range (req/s) | Knee per run (req/s) | Y |
|---|---|---|---|
| books | 10–100, 100–1,000, 1,000–10,000 | none, none, none | Not reached below L = 6,000 req/s |
| login | 20–200 | 140, 120, 80 | 120 (provisional) |

Books, 1,000–10,000 req/s, run 1, mean CPU per lms-books task by step: 79, 83, 122, 136, 177, 195, 205, 224, 238, 231%. The service shows saturation of its CPU above about 8,000 req/s, but the generator reached its 1,000 virtual users first, from the 7,000 req/s step.

### 3.2 Peak and scaling

Pending ES-LOAD-01 and ES-SCALE-01.

## 4. Adverse effects

| Effect | Cause | Mitigation in this setup |
|---|---|---|
| Reaction time | The rule needs 60 s above 500 ms, the evaluation runs every 10 s and a new Spring Boot instance needs its start time plus the health checks before it receives requests. | The rise of the peak profile lasts 2 min, so the first scale-up falls inside the 5 min hold. The measured delay is read from the decision log and the timeline. |
| Oscillation | Scaling up lowers p95, and a low rate can follow a short dip. | Separate rules with different periods (60 s up, 180 s down), a down rule based on the rate and not on latency, and a restart of both timers after each change. |
| Shared machine | k6, the databases, RabbitMQ and every instance share the CPU and memory of one host. An extra instance competes with the others and with the load generator. | A maximum of 4 instances. Results are compared only with each other. |
| Cold instances | A new instance serves its first requests with a cold JIT and empty caches. | Visible as a short p95 rise after each scale-up in the timeline. |
| Other workloads on the machine | Other lanes ran Testcontainers builds and a complete stack (lms-bgtest with its own k6 traffic) on the local engine during some runs. | The runner records the other containers at the start and end of each run in `command.txt`. Runs with other heavy containers are marked in `incident.txt` and are not used alone for a conclusion. |
| Memory not visible | `docker stats` inside the stand-in host returns `0B / 0B` for memory. | The release of resources in ES-SCALE-02 is shown by CPU and by the instance count. |
| Slow scale-down | 180 s per step means that one step down fits in the 5 min fall. | Accepted: removing capacity too early is the larger risk. |
