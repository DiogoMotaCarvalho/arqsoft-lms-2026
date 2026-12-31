# arq-compare-mono-x1/2026-12-30-6a3b13c

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

## Hold at 1.5 × Y (120 s to 420 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 180929 (179248 to 181170) | 1449.3 (1430.0 to 1501.2) | 2219.4 (2216.6 to 2234.1) | 2558.5 (2550.2 to 2570.8) | 3.20 (3.16 to 3.29) |
| book_by_isbn | 64954 (64363 to 65191) | 1443.2 (1419.6 to 1489.5) | 2205.6 (2200.1 to 2212.7) | 2535.0 (2530.3 to 2554.4) | 0.00 (0.00 to 0.00) |
| books_by_title | 48682 (48335 to 48756) | 1440.3 (1418.8 to 1490.7) | 2205.5 (2202.6 to 2226.6) | 2541.6 (2541.5 to 2554.1) | 0.00 (0.00 to 0.00) |
| login | 24546 (24379 to 24608) | 1513.1 (1490.0 to 1563.9) | 2284.4 (2273.7 to 2287.6) | 2616.4 (2611.6 to 2627.4) | 0.00 (0.00 to 0.00) |
| create_lending | 24260 (24015 to 24380) | 1464.7 (1450.9 to 1512.6) | 2230.0 (2225.7 to 2246.3) | 2559.8 (2552.8 to 2589.0) | 23.93 (23.65 to 24.50) |
| return_lending | 18305 (18156 to 18417) | 1386.4 (1371.3 to 1461.9) | 2200.8 (2188.0 to 2207.3) | 2531.4 (2529.2 to 2545.0) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 603.1 (597.5 to 603.9)

## Hold at 0.2 × Y (450 s to 750 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 27594 (27578 to 27645) | 1.1 (1.1 to 1.1) | 71.7 (71.6 to 71.9) | 75.6 (75.2 to 75.8) | 0.08 (0.04 to 0.09) |
| book_by_isbn | 9594 (9576 to 9678) | 0.9 (0.8 to 0.9) | 1.5 (1.5 to 1.5) | 2.6 (2.6 to 3.1) | 0.00 (0.00 to 0.00) |
| books_by_title | 7237 (7124 to 7290) | 1.0 (0.9 to 1.0) | 1.6 (1.6 to 1.6) | 3.0 (2.5 to 3.3) | 0.00 (0.00 to 0.00) |
| login | 3585 (3427 to 3614) | 71.0 (71.0 to 71.0) | 76.9 (76.3 to 76.9) | 83.8 (83.4 to 86.1) | 0.00 (0.00 to 0.00) |
| create_lending | 3605 (3601 to 3669) | 35.3 (34.9 to 35.4) | 43.1 (42.6 to 43.3) | 53.1 (53.0 to 54.4) | 0.61 (0.31 to 0.68) |
| return_lending | 3594 (3579 to 3644) | 1.8 (1.7 to 1.8) | 2.3 (2.3 to 2.4) | 3.5 (3.4 to 3.5) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 92.0 (91.9 to 92.2)

## Whole load phase (rise, peak, fall and low)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 267072 (265230 to 267174) | 1169.6 (1126.7 to 1285.0) | 2156.1 (2150.2 to 2167.0) | 2496.3 (2496.0 to 2502.0) | 2.46 (2.45 to 2.56) |
| book_by_isbn | 95053 (94618 to 95544) | 1194.4 (1149.6 to 1281.8) | 2144.8 (2137.4 to 2152.1) | 2481.4 (2478.6 to 2486.6) | 0.00 (0.00 to 0.00) |
| books_by_title | 71157 (71109 to 71520) | 1195.3 (1148.5 to 1285.2) | 2148.5 (2135.6 to 2158.9) | 2488.5 (2482.7 to 2493.2) | 0.00 (0.00 to 0.00) |
| login | 35674 (35632 to 35880) | 1274.7 (1237.7 to 1366.3) | 2218.9 (2214.9 to 2233.0) | 2568.4 (2565.3 to 2569.5) | 0.00 (0.00 to 0.00) |
| create_lending | 35483 (35198 to 35979) | 1191.6 (1183.3 to 1313.4) | 2171.7 (2164.3 to 2177.8) | 2507.1 (2504.8 to 2517.2) | 18.54 (18.44 to 19.01) |
| return_lending | 28893 (28631 to 29105) | 620.4 (620.1 to 1037.0) | 2118.0 (2112.1 to 2134.3) | 2463.5 (2443.2 to 2472.2) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 356.1 (353.6 to 356.2)

Lendings answered 403 or 409 with a body (%): 18.66 (18.57 to 19.11). A 409 is an integrity or version conflict and is counted as an error in the tables; a 403 with a body is a business rule and is counted as served.

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 330 | 14.9 | 91.4 | 527 | 756 |
| lms-mono_app | 333 | 428.4 | 894.6 | 573 | 647 |
| lms-mono_db | 333 | 71.8 | 253.6 | 70 | 84 |

Total of the mean CPU % over the services: 515.1
