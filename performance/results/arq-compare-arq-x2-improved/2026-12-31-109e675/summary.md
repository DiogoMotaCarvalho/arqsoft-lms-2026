# arq-compare-arq-x2-improved/2026-12-31-109e675

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

## Hold at 1.5 × Y (120 s to 420 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 182708 (176957 to 189361) | 7.0 (6.4 to 7.1) | 12434.7 (12021.6 to 13047.5) | 18383.3 (17582.4 to 18464.4) | 0.15 (0.14 to 0.29) |
| book_by_isbn | 63879 (61956 to 66136) | 3.5 (3.2 to 3.6) | 15.1 (13.2 to 15.9) | 35.0 (27.7 to 37.9) | 0.00 (0.00 to 0.00) |
| books_by_title | 47743 (46364 to 49762) | 3.7 (3.4 to 3.8) | 16.1 (13.8 to 16.1) | 35.7 (28.7 to 38.4) | 0.00 (0.00 to 0.00) |
| login | 23360 (22362 to 24008) | 11827.4 (11505.4 to 12241.5) | 20824.3 (20326.0 to 21396.3) | 26588.4 (25928.7 to 27058.7) | 0.46 (0.40 to 1.72) |
| create_lending | 23934 (23191 to 24808) | 39.9 (35.7 to 41.2) | 112.3 (108.4 to 115.1) | 177.0 (158.9 to 227.3) | 0.59 (0.46 to 0.61) |
| return_lending | 23792 (23084 to 24647) | 14.0 (13.9 to 15.2) | 48.1 (41.1 to 48.7) | 85.2 (65.6 to 112.2) | 0.07 (0.06 to 0.07) |

Throughput (requests per second): 609.0 (589.9 to 631.2)

## Hold at 0.2 × Y (450 s to 750 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 27639 (27613 to 27683) | 2.4 (2.4 to 2.6) | 70.2 (70.1 to 70.7) | 74.8 (74.2 to 77.7) | 0.00 (0.00 to 0.01) |
| book_by_isbn | 9616 (9472 to 9794) | 1.6 (1.6 to 1.8) | 3.2 (3.2 to 3.7) | 6.0 (5.4 to 6.6) | 0.00 (0.00 to 0.00) |
| books_by_title | 7262 (7016 to 7286) | 1.9 (1.8 to 2.0) | 3.5 (3.3 to 3.8) | 6.2 (5.7 to 6.6) | 0.00 (0.00 to 0.00) |
| login | 3609 (3573 to 3621) | 69.7 (69.6 to 70.0) | 76.2 (75.5 to 84.8) | 102.6 (85.6 to 5508.5) | 0.00 (0.00 to 0.00) |
| create_lending | 3615 (3586 to 3642) | 12.8 (12.5 to 12.8) | 17.7 (17.7 to 19.8) | 29.0 (25.6 to 29.1) | 0.00 (0.00 to 0.00) |
| return_lending | 3615 (3586 to 3642) | 3.0 (3.0 to 3.2) | 5.3 (5.3 to 6.1) | 9.2 (8.8 to 10.0) | 0.00 (0.00 to 0.11) |

Throughput (requests per second): 92.1 (92.0 to 92.3)

## Whole load phase (rise, peak, fall and low)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 268505 (262454 to 275884) | 5.9 (5.5 to 6.0) | 11565.2 (11203.4 to 12065.5) | 17742.3 (17015.9 to 17797.5) | 0.11 (0.10 to 0.20) |
| book_by_isbn | 93638 (91575 to 95938) | 3.0 (2.8 to 3.1) | 14.0 (12.3 to 14.5) | 34.7 (27.2 to 35.7) | 0.00 (0.00 to 0.00) |
| books_by_title | 69819 (68508 to 72022) | 3.2 (3.0 to 3.2) | 14.8 (12.8 to 14.8) | 35.3 (27.9 to 35.7) | 0.00 (0.00 to 0.00) |
| login | 35060 (34104 to 35976) | 7895.6 (7552.1 to 8499.0) | 18672.8 (18101.4 to 18982.0) | 25354.8 (23701.2 to 26246.1) | 0.33 (0.29 to 1.13) |
| create_lending | 35079 (34200 to 36061) | 31.5 (28.7 to 32.8) | 101.8 (98.5 to 108.2) | 171.0 (154.1 to 196.7) | 0.45 (0.37 to 0.47) |
| return_lending | 34909 (34067 to 35887) | 11.6 (11.3 to 12.4) | 44.6 (38.7 to 44.9) | 81.0 (64.5 to 96.4) | 0.05 (0.05 to 0.06) |

Throughput (requests per second): 358.0 (350.0 to 367.9)

Lendings answered 403 or 409 with a body (%): 0.48 (0.39 to 0.48). A 409 is an integrity or version conflict and is counted as an error in the tables; a 403 with a body is a business rule and is counted as served.

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 354 | 16.4 | 72.8 | 447 | 700 |
| lms-arq_books-db | 354 | 8.3 | 36.5 | 98 | 153 |
| lms-arq_lendings-db | 354 | 39.8 | 146.1 | 138 | 204 |
| lms-arq_lendings-mongo | 354 | 25.6 | 133.3 | 144 | 310 |
| lms-arq_lms-authnusers | 707 | 166.6 | 748.6 | 470 | 544 |
| lms-arq_lms-books | 708 | 16.1 | 64.5 | 528 | 581 |
| lms-arq_lms-gateway | 708 | 13.7 | 77.7 | 352 | 411 |
| lms-arq_lms-lendings | 708 | 31.5 | 114.2 | 547 | 647 |
| lms-arq_lms-library-process | 708 | 0.8 | 14.3 | 371 | 409 |
| lms-arq_lms-readers | 708 | 0.9 | 12.1 | 424 | 452 |
| lms-arq_monolith | 354 | 8.0 | 52.4 | 457 | 470 |
| lms-arq_monolith-db | 354 | 4.2 | 34.7 | 61 | 78 |
| lms-arq_process-db | 354 | 0.2 | 2.3 | 58 | 58 |
| lms-arq_rabbitmq | 354 | 19.1 | 140.1 | 212 | 352 |
| lms-arq_readers-db | 354 | 0.3 | 2.9 | 61 | 61 |
| lms-arq_users-db | 354 | 1.3 | 5.2 | 66 | 70 |

Total of the mean CPU % over the services: 353.1
