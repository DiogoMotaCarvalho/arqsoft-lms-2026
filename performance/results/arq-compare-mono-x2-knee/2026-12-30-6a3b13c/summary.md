# arq-compare-mono-x2-knee/2026-12-30-6a3b13c

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

## run-1

| Step | Target it/s | Requests | Achieved req/s | Dropped iterations | Statuses | p95 ms | Errors % | Over the limits |
|---|---|---|---|---|---|---|---|---|
| 0 | 25 | 1739 | 29.0 | 0 | 200:1500 201:239 | 74 | 0.00 | no |
| 1 | 50 | 3452 | 57.5 | 0 | 200:2999 201:453 | 74 | 0.00 | no |
| 2 | 100 | 6908 | 115.1 | 0 | 200:5996 201:909 409:3 | 73 | 0.04 | no |
| 3 | 150 | 10348 | 172.5 | 0 | 200:8995 201:1352 409:1 | 73 | 0.01 | no |
| 4 | 200 | 13790 | 229.8 | 0 | 200:11973 201:1791 409:26 | 73 | 0.19 | no |
| 5 | 250 | 17141 | 285.7 | 0 | 200:14922 201:2151 409:68 | 73 | 0.40 | no |
| 6 | 300 | 20500 | 341.7 | 0 | 200:17797 201:2508 409:195 | 75 | 0.95 | no |
| 7 | 400 | 26940 | 449.0 | 0 | 200:23385 201:2946 409:609 | 94 | 2.26 | yes |
| 8 | 500 | 32996 | 549.9 | 0 | 200:28513 201:3023 409:1460 | 478 | 4.43 | yes |
| 9 | 600 | 33550 | 559.2 | 2675 | 200:28906 201:2650 403:19 409:1975 | 4420 | 5.92 | yes |
| 10 | 800 | 39345 | 655.8 | 9732 | 0:22261 200:14641 201:1077 403:703 409:663 | 8147 | 58.26 | yes |
| 11 | 1000 | 60002 | 1000.0 | 0 | 0:60002 | 0 | 100.00 | yes |
| 12 | 1200 | 71998 | 1200.0 | 0 | 0:71998 | 0 | 100.00 | yes |

## run-2

| Step | Target it/s | Requests | Achieved req/s | Dropped iterations | Statuses | p95 ms | Errors % | Over the limits |
|---|---|---|---|---|---|---|---|---|

## run-3

| Step | Target it/s | Requests | Achieved req/s | Dropped iterations | Statuses | p95 ms | Errors % | Over the limits |
|---|---|---|---|---|---|---|---|---|

Latency-only knee per run (p95 > 500 ms, errors ignored): 600, not reached, not reached

Knee per run: 400, not reached, not reached

Y (median knee): not reached in every run

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 113 | 20.0 | 90.9 | 1106 | 3865 |
| lms-mono_app | 220 | 183.3 | 496.1 | 490 | 871 |
| lms-mono_db | 115 | 41.3 | 198.8 | 81 | 105 |

Total of the mean CPU % over the services: 244.6
