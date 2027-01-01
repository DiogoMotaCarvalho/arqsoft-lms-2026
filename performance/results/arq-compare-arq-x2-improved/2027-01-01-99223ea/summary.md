# arq-compare-arq-x2-improved/2027-01-01-99223ea

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

## Hold at 1.5 × Y (120 s to 420 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 206519 (206345 to 206726) | 2.0 (2.0 to 2.1) | 12.1 (12.1 to 12.3) | 26.6 (24.7 to 26.9) | 0.02 (0.02 to 0.03) |
| book_by_isbn | 72109 (71873 to 72164) | 1.3 (1.3 to 1.3) | 3.5 (3.4 to 3.8) | 14.9 (14.3 to 16.7) | 0.00 (0.00 to 0.00) |
| books_by_title | 53860 (53837 to 54133) | 1.3 (1.3 to 1.4) | 3.8 (3.6 to 4.0) | 13.9 (13.5 to 14.6) | 0.00 (0.00 to 0.00) |
| login | 26914 (26811 to 26933) | 2.9 (2.9 to 3.0) | 6.0 (5.7 to 6.5) | 21.0 (20.4 to 21.8) | 0.00 (0.00 to 0.00) |
| create_lending | 26805 (26733 to 27001) | 10.2 (10.0 to 10.4) | 19.6 (18.7 to 19.8) | 88.4 (65.0 to 89.5) | 0.12 (0.11 to 0.17) |
| return_lending | 26757 (26692 to 26968) | 3.6 (3.6 to 3.8) | 8.4 (7.9 to 8.8) | 27.5 (26.1 to 33.0) | 0.02 (0.01 to 0.04) |

Throughput (requests per second): 688.4 (687.8 to 689.1)

## Hold at 0.2 × Y (450 s to 750 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 27584 (27551 to 27606) | 2.3 (2.3 to 2.4) | 15.3 (15.1 to 15.7) | 25.1 (24.6 to 25.5) | 0.00 (0.00 to 0.01) |
| book_by_isbn | 9643 (9587 to 9683) | 1.7 (1.6 to 1.7) | 3.2 (3.1 to 3.4) | 5.9 (5.7 to 6.4) | 0.00 (0.00 to 0.00) |
| books_by_title | 7240 (7163 to 7346) | 1.9 (1.9 to 1.9) | 3.4 (3.4 to 3.6) | 6.2 (5.9 to 6.2) | 0.00 (0.00 to 0.00) |
| login | 3526 (3479 to 3588) | 2.9 (2.9 to 3.0) | 65.1 (64.1 to 65.1) | 73.3 (73.1 to 74.7) | 0.00 (0.00 to 0.00) |
| create_lending | 3587 (3551 to 3606) | 14.0 (14.0 to 14.3) | 20.2 (20.0 to 21.0) | 33.6 (31.4 to 41.0) | 0.00 (0.00 to 0.06) |
| return_lending | 3585 (3551 to 3606) | 2.9 (2.9 to 3.0) | 5.0 (4.9 to 5.2) | 10.2 (9.2 to 12.3) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 91.9 (91.8 to 92.0)

## Whole load phase (rise, peak, fall and low)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 292834 (292528 to 292950) | 2.1 (2.1 to 2.2) | 12.4 (12.4 to 12.5) | 23.6 (23.5 to 24.7) | 0.02 (0.01 to 0.02) |
| book_by_isbn | 102125 (102061 to 102358) | 1.3 (1.3 to 1.4) | 3.6 (3.4 to 3.7) | 11.9 (11.1 to 12.4) | 0.00 (0.00 to 0.00) |
| books_by_title | 76571 (76054 to 76630) | 1.4 (1.4 to 1.4) | 3.8 (3.7 to 3.9) | 11.5 (11.1 to 12.4) | 0.00 (0.00 to 0.00) |
| login | 37951 (37930 to 38119) | 3.0 (3.0 to 3.1) | 6.4 (6.1 to 6.7) | 38.8 (34.1 to 51.9) | 0.00 (0.00 to 0.00) |
| create_lending | 38111 (37977 to 38236) | 10.1 (10.1 to 10.3) | 19.2 (18.7 to 19.4) | 57.2 (53.5 to 61.9) | 0.10 (0.09 to 0.14) |
| return_lending | 38076 (37930 to 38183) | 3.5 (3.5 to 3.6) | 8.2 (7.8 to 8.3) | 23.4 (22.8 to 25.1) | 0.02 (0.02 to 0.04) |

Throughput (requests per second): 390.4 (390.0 to 390.6)

Lendings answered 403 or 409 with a body (%): 0.12 (0.09 to 0.14). A 409 is an integrity or version conflict and is counted as an error in the tables; a 403 with a body is a business rule and is counted as served.

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 362 | 14.2 | 48.3 | 88 | 146 |
| lms-arq_books-db | 363 | 8.5 | 49.2 | 100 | 131 |
| lms-arq_lendings-db | 363 | 39.3 | 142.1 | 145 | 211 |
| lms-arq_lendings-mongo | 363 | 27.5 | 133.8 | 132 | 306 |
| lms-arq_lms-authnusers | 726 | 9.7 | 55.3 | 465 | 541 |
| lms-arq_lms-books | 726 | 15.4 | 76.4 | 541 | 608 |
| lms-arq_lms-gateway | 726 | 12.5 | 51.7 | 314 | 331 |
| lms-arq_lms-lendings | 726 | 31.3 | 114.6 | 535 | 613 |
| lms-arq_lms-library-process | 726 | 0.8 | 43.1 | 371 | 389 |
| lms-arq_lms-readers | 726 | 0.8 | 12.1 | 424 | 450 |
| lms-arq_monolith | 363 | 7.8 | 51.9 | 483 | 549 |
| lms-arq_monolith-db | 363 | 4.1 | 25.4 | 63 | 82 |
| lms-arq_process-db | 363 | 0.2 | 4.5 | 58 | 58 |
| lms-arq_rabbitmq | 363 | 13.7 | 135.6 | 187 | 297 |
| lms-arq_readers-db | 363 | 0.2 | 2.5 | 61 | 61 |
| lms-arq_users-db | 363 | 1.0 | 4.3 | 63 | 64 |

Total of the mean CPU % over the services: 187.1
