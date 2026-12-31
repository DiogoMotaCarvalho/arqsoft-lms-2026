# arq-compare-arq-x2-reads-improved/2026-12-31-109e675

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

## Hold at 1.5 × Y (120 s to 420 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 179829 (179700 to 179851) | 1.9 (1.8 to 1.9) | 152.2 (146.7 to 154.2) | 366.3 (332.1 to 386.5) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 84689 (84547 to 84955) | 1.5 (1.5 to 1.5) | 5.8 (5.7 to 5.9) | 13.4 (13.3 to 15.2) | 0.00 (0.00 to 0.00) |
| books_by_title | 63219 (63013 to 63582) | 1.6 (1.5 to 1.6) | 6.1 (5.9 to 6.2) | 13.7 (12.8 to 14.8) | 0.00 (0.00 to 0.00) |
| login | 31792 (31722 to 31861) | 105.4 (104.5 to 105.4) | 384.9 (349.2 to 404.1) | 605.7 (593.0 to 628.6) | 0.00 (0.00 to 0.00) |
| create_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |
| return_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |

Throughput (requests per second): 599.4 (599.0 to 599.5)

## Hold at 0.2 × Y (450 s to 750 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 24001 (24000 to 24003) | 1.6 (1.5 to 1.8) | 69.7 (69.3 to 72.6) | 76.3 (75.8 to 76.8) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 11321 (11284 to 11366) | 1.3 (1.3 to 1.4) | 2.5 (2.5 to 2.5) | 4.9 (4.1 to 4.9) | 0.00 (0.00 to 0.00) |
| books_by_title | 8450 (8406 to 8544) | 1.5 (1.5 to 1.7) | 2.7 (2.7 to 2.7) | 4.8 (4.5 to 5.0) | 0.00 (0.00 to 0.00) |
| login | 4187 (4172 to 4274) | 68.1 (67.7 to 71.3) | 77.0 (76.0 to 77.5) | 89.0 (88.4 to 95.2) | 0.00 (0.00 to 0.00) |
| create_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |
| return_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |

Throughput (requests per second): 80.0 (80.0 to 80.0)

## Whole load phase (rise, peak, fall and low)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 254738 (254690 to 254789) | 1.8 (1.7 to 1.9) | 128.9 (124.4 to 130.0) | 348.1 (290.6 to 359.4) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 119843 (119627 to 120396) | 1.5 (1.4 to 1.5) | 5.5 (5.4 to 5.6) | 12.8 (12.1 to 13.1) | 0.00 (0.00 to 0.00) |
| books_by_title | 89809 (89355 to 90235) | 1.6 (1.5 to 1.6) | 5.8 (5.6 to 5.8) | 12.5 (12.4 to 13.4) | 0.00 (0.00 to 0.00) |
| login | 45038 (44876 to 45038) | 92.4 (91.7 to 92.9) | 365.7 (307.3 to 378.0) | 574.3 (567.2 to 611.0) | 0.00 (0.00 to 0.00) |
| create_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |
| return_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |

Throughput (requests per second): 339.6 (339.6 to 339.7)

Lendings answered 403 or 409 with a body (%): n/a. A 409 is an integrity or version conflict and is counted as an error in the tables; a 403 with a body is a business rule and is counted as served.

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 358 | 11.8 | 66.5 | 91 | 133 |
| lms-arq_books-db | 358 | 2.0 | 7.5 | 68 | 70 |
| lms-arq_lendings-db | 358 | 0.3 | 2.5 | 66 | 66 |
| lms-arq_lendings-mongo | 358 | 4.7 | 44.5 | 122 | 282 |
| lms-arq_lms-authnusers | 716 | 196.8 | 587.0 | 453 | 472 |
| lms-arq_lms-books | 716 | 10.3 | 70.4 | 525 | 586 |
| lms-arq_lms-gateway | 716 | 10.7 | 65.1 | 326 | 339 |
| lms-arq_lms-lendings | 716 | 1.1 | 33.9 | 498 | 522 |
| lms-arq_lms-library-process | 716 | 0.8 | 12.3 | 375 | 404 |
| lms-arq_lms-readers | 716 | 0.9 | 26.6 | 423 | 464 |
| lms-arq_monolith | 358 | 0.5 | 7.7 | 449 | 468 |
| lms-arq_monolith-db | 358 | 0.1 | 3.7 | 44 | 45 |
| lms-arq_process-db | 358 | 0.2 | 1.7 | 58 | 58 |
| lms-arq_rabbitmq | 358 | 10.0 | 143.3 | 152 | 220 |
| lms-arq_readers-db | 358 | 0.2 | 2.4 | 61 | 61 |
| lms-arq_users-db | 358 | 1.6 | 5.0 | 67 | 71 |

Total of the mean CPU % over the services: 251.9
