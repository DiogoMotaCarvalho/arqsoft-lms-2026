# Load campaigns in staging

Campaigns ES-LOAD-01, ES-SCALE-01 and ES-SCALE-02 of the measurement protocol (`docs/odsoft/protocol/README.md`, version 1.1). Rubric items 3.4 and 3.5.

All numbers come from `tables.md`, which `performance/report.sh` generates from the raw results in `performance/results/`. No table is written by hand.

## 1. Status

All campaigns ran on the stand-in host with no other heavy container on the local engine (the `other containers` lines of each `command.txt`), except where noted.

| Campaign | Deployed commit | Result | Raw results |
|---|---|---|---|
| Y-STEP-books | lms-books 860f175 | No knee below the generator limit L = 6,000 req/s | `performance/results/Y-STEP-books/2026-12-29-860f175-2-steps-1000-10000` |
| Y-STEP-login | lms-authnusers ed12566 | Y = 140 req/s (140, 140, 140) | `performance/results/Y-STEP-login/2026-12-30-ed12566` |
| ES-LOAD-01 | lms-authnusers ed12566 | Not met at the edge: p95 1,169–1,436 ms in the 30 s interval at about 130 req/s | `performance/results/ES-LOAD-01/2026-12-30-ed12566` |
| ES-SCALE-01 | lms-authnusers ed12566 | Script met (2 → 3 → 4 instances in every run); no improvement of p95 or throughput | `performance/results/ES-SCALE-01/2026-12-30-ed12566` |
| ES-SCALE-02 | lms-authnusers ed12566 | Script met (4 → 3 after 185 s below 0.5 × Y, never below 2); release of CPU visible, memory not measurable | `performance/results/ES-SCALE-01/2026-12-30-ed12566` |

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
| login | 20–200 | 140, 140, 140 | 140 |

Books, 1,000–10,000 req/s, run 1, mean CPU per lms-books task by step: 79, 83, 122, 136, 177, 195, 205, 224, 238, 231%. Every load response had status 200 with a body of about 540 bytes. From the 7,000 req/s step on, k6 reached its 1,000 virtual users and dropped iterations, so the generator, not the service, set the limit. The scaling campaigns therefore use the login workload, which is limited by the BCrypt cost of lms-authnusers: the throughput stays at about 133 req/s from the 140 req/s step on, while k6 uses at most 22% CPU.

### 3.2 Peak and scaling

Peak profile with Y = 140 req/s: rise from 28 to 210 req/s in 2 min, hold 5 min, fall to 28 req/s, hold 5 min. Values per 30 s interval come from `performance/timeline.sh`; the decisions come from `run-N-scale.log`; the CPU per minute comes from `performance/resources.sh`. All tables are in `tables.md`.

**ES-LOAD-01 (2 fixed instances).**

| Interval | Offered rate | p95 run 1 / 2 / 3 (ms) | Errors |
|---|---|---|---|
| 0–30 s | about 50 req/s | 74 / 76 / 74 | 0% |
| 30–60 s | about 96 req/s | 105 / 216 / 103 | 0% |
| 60–90 s | about 130 req/s | 1,275 / 1,169 / 1,436 | 0% |
| Hold at 210 req/s | above Y | about 11,000 | 10–25% per interval |
| 480–750 s (fall) | 28 req/s | 70–74 | 0% |

The criterion holds at 50 and 96 req/s and after the peak, but not in the interval at about 130 req/s, just below Y. The step profile holds each rate for 60 s; the peak profile reaches 130 req/s after a minute of rising load, when a queue has already formed. The capacity knee measured with steps therefore overestimates the rate that the service sustains during a rise. The service recovers without errors as soon as the rate falls.

**ES-SCALE-01 (scale-up).** In every run the script added an instance after 61–71 s with p95 above 500 ms (2 → 3 at 150–166 s after the start, 3 → 4 72–88 s later). Compared with ES-LOAD-01, the new measurement shows no improvement: median p95 13,586 ms against 10,613 ms, throughput 83 against 87 req/s, errors 12.6% in both. The CPU of all lms-authnusers tasks stays at about 1,050–1,200% with 2, 3 or 4 instances, which is the CPU of the 12 cores of the single host. New instances share the same cores and add their start-up cost, so they cannot add capacity.

**ES-SCALE-02 (scale-down).** In every run the script removed one instance 185 s after the rate fell below 0.5 × Y (4 → 3, at about 11 min 15 s), and never went below 2. The CPU of the lms-authnusers tasks fell from about 1,100% during the hold to about 190% during the fall. Memory cannot be shown, because `docker stats` inside the stand-in host returns `0B / 0B`. One step down fits in the 5 min fall, so the runs end at 3 instances; the runner resets the service to 2 before the next run.

## 4. Adverse effects

| Effect | Cause | Mitigation in this setup |
|---|---|---|
| Reaction time | Measured: the first instance came 62–69 s after p95 passed 500 ms, about 2 min 40 s after the start of the rise. The rule needs 60 s above 500 ms, the evaluation runs every 10 s and a new Spring Boot instance needs its start time plus the health checks before it receives requests. | The rise of the peak profile lasts 2 min, so the first scale-up falls inside the 5 min hold. The measured delay is read from the decision log and the timeline. |
| Oscillation | Scaling up lowers p95, and a low rate can follow a short dip. | Separate rules with different periods (60 s up, 180 s down), a down rule based on the rate and not on latency, and a restart of both timers after each change. |
| Shared machine | k6, the databases, RabbitMQ and every instance share the CPU and memory of one host. Measured: the lms-authnusers tasks use about 1,100% CPU with 2, 3 or 4 instances, so scaling did not improve p95 or throughput. | A maximum of 4 instances. Results are compared only with each other. On a single host, scaling is useful only when an instance is limited by something other than the shared CPU, for example a connection pool or a thread pool. |
| Cold instances | A new instance serves its first requests with a cold JIT and empty caches. | Visible as a short p95 rise after each scale-up in the timeline. |
| Other workloads on the machine | Other lanes ran Testcontainers builds and a complete stack (lms-bgtest with its own k6 traffic) on the local engine during some runs. | The runner records the other containers at the start and end of each run in `command.txt`. Runs with other heavy containers are marked in `incident.txt` and are not used alone for a conclusion. |
| Memory not visible | `docker stats` inside the stand-in host returns `0B / 0B` for memory. | The release of resources in ES-SCALE-02 is shown by CPU and by the instance count. |
| Slow scale-down | 180 s per step means that one step down fits in the 5 min fall. | Accepted: removing capacity too early is the larger risk. |
