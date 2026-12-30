# arq-compare-mono-x2/2026-12-30-6a3b13c

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

## Hold at 1.5 × Y (120 s to 420 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 192967 (190738 to 193058) | 211.5 (164.6 to 234.3) | 2122.8 (1899.1 to 2241.5) | 2953.7 (2750.3 to 3077.4) | 5.25 (5.21 to 5.43) |
| book_by_isbn | 70489 (69817 to 71087) | 179.7 (126.0 to 206.2) | 2106.2 (1886.9 to 2215.6) | 2951.6 (2730.4 to 3016.2) | 0.00 (0.00 to 0.00) |
| books_by_title | 53010 (52514 to 53139) | 182.3 (128.8 to 206.0) | 2100.2 (1896.2 to 2221.7) | 2937.7 (2752.1 to 3099.1) | 0.00 (0.00 to 0.00) |
| login | 26516 (26156 to 26541) | 345.7 (292.2 to 376.3) | 2207.7 (1931.5 to 2356.0) | 2987.2 (2824.9 to 3146.4) | 0.00 (0.00 to 0.00) |
| create_lending | 26341 (26197 to 26587) | 222.9 (166.1 to 257.5) | 2168.0 (1969.2 to 2283.6) | 2986.4 (2800.3 to 3135.2) | 38.74 (37.93 to 39.42) |
| return_lending | 16003 (15910 to 16456) | 70.6 (50.0 to 80.5) | 2004.5 (1778.2 to 2174.6) | 2822.0 (2658.3 to 2990.9) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 643.2 (635.8 to 643.5)

## Hold at 0.2 × Y (450 s to 750 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 27566 (27515 to 27617) | 1.4 (1.4 to 1.5) | 72.0 (71.9 to 72.4) | 75.7 (75.6 to 76.1) | 0.05 (0.03 to 0.06) |
| book_by_isbn | 9609 (9523 to 9693) | 1.1 (1.1 to 1.1) | 1.7 (1.7 to 1.9) | 2.9 (2.8 to 3.2) | 0.00 (0.00 to 0.00) |
| books_by_title | 7196 (7170 to 7324) | 1.2 (1.2 to 1.2) | 1.9 (1.8 to 2.0) | 3.4 (3.0 to 3.6) | 0.00 (0.00 to 0.00) |
| login | 3556 (3528 to 3659) | 71.3 (71.2 to 71.7) | 76.9 (76.5 to 77.2) | 84.8 (84.6 to 85.3) | 0.00 (0.00 to 0.00) |
| create_lending | 3581 (3534 to 3625) | 33.3 (33.1 to 33.6) | 41.7 (40.7 to 42.7) | 52.7 (49.8 to 59.2) | 0.42 (0.25 to 0.48) |
| return_lending | 3566 (3517 to 3617) | 2.0 (2.0 to 2.0) | 2.7 (2.7 to 3.0) | 4.1 (3.8 to 5.4) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 91.9 (91.7 to 92.1)

## Whole load phase (rise, peak, fall and low)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 278929 (276900 to 279012) | 71.5 (62.3 to 72.3) | 1998.0 (1739.0 to 2100.0) | 2857.3 (2691.0 to 2961.4) | 4.04 (4.03 to 4.18) |
| book_by_isbn | 100822 (100143 to 101310) | 15.7 (12.4 to 20.4) | 1990.7 (1735.2 to 2087.5) | 2850.2 (2671.7 to 2919.7) | 0.00 (0.00 to 0.00) |
| books_by_title | 75784 (75273 to 76048) | 16.3 (13.1 to 21.3) | 1989.5 (1736.4 to 2101.7) | 2843.8 (2703.8 to 2971.7) | 0.00 (0.00 to 0.00) |
| login | 37887 (37406 to 38054) | 181.2 (170.1 to 187.7) | 2092.8 (1799.7 to 2203.1) | 2926.2 (2749.3 to 3062.3) | 0.00 (0.00 to 0.00) |
| create_lending | 37752 (37524 to 37828) | 57.7 (53.0 to 64.1) | 2057.9 (1815.0 to 2148.8) | 2910.4 (2749.9 to 3027.8) | 30.05 (29.75 to 30.60) |
| return_lending | 26250 (26243 to 26517) | 8.0 (7.5 to 8.0) | 1756.3 (1536.0 to 1840.9) | 2712.6 (2520.2 to 2836.8) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 371.9 (369.2 to 372.0)

Lendings answered 403 or 409 with a body (%): 30.06 (29.76 to 30.61). A 409 is an integrity or version conflict and is counted as an error in the tables; a 403 with a body is a business rule and is counted as served.

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 329 | 14.8 | 53.6 | 423 | 761 |
| lms-mono_app | 662 | 238.5 | 556.1 | 664 | 866 |
| lms-mono_db | 331 | 71.5 | 224.1 | 101 | 113 |

Total of the mean CPU % over the services: 324.8
