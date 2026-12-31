# arq-compare-arq-x2-reads/2026-12-31-7bef742

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

## Hold at 1.5 × Y (120 s to 420 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 179886 (179877 to 179917) | 3.5 (3.4 to 3.5) | 323.4 (222.0 to 508.2) | 668.9 (434.6 to 1020.7) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 84649 (84229 to 84870) | 2.8 (2.8 to 2.9) | 9.0 (8.5 to 9.7) | 17.5 (16.2 to 20.4) | 0.00 (0.00 to 0.00) |
| books_by_title | 63559 (63206 to 63874) | 3.1 (3.0 to 3.1) | 9.2 (8.7 to 10.0) | 17.7 (16.4 to 21.6) | 0.00 (0.00 to 0.00) |
| login | 31810 (31669 to 31814) | 189.3 (145.5 to 274.5) | 693.4 (449.2 to 1044.7) | 1036.3 (639.2 to 1377.5) | 0.00 (0.00 to 0.00) |
| create_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |
| return_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |

Throughput (requests per second): 599.6 (599.6 to 599.7)

## Hold at 0.2 × Y (450 s to 750 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 24000 (23996 to 24000) | 1.9 (1.9 to 2.0) | 69.8 (69.8 to 71.5) | 75.3 (75.1 to 77.0) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 11291 (11236 to 11320) | 1.7 (1.7 to 1.8) | 2.9 (2.8 to 3.1) | 5.2 (5.1 to 5.4) | 0.00 (0.00 to 0.00) |
| books_by_title | 8452 (8418 to 8500) | 1.8 (1.8 to 1.9) | 3.0 (3.0 to 3.3) | 5.7 (5.5 to 7.2) | 0.00 (0.00 to 0.00) |
| login | 4262 (4209 to 4308) | 68.0 (68.0 to 68.8) | 75.9 (75.5 to 77.3) | 84.3 (83.5 to 86.8) | 0.00 (0.00 to 0.00) |
| create_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |
| return_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |

Throughput (requests per second): 80.0 (80.0 to 80.0)

## Whole load phase (rise, peak, fall and low)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 254815 (254805 to 254896) | 3.2 (3.2 to 3.2) | 248.6 (182.4 to 382.9) | 593.0 (392.6 to 946.7) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 119729 (119400 to 120019) | 2.6 (2.6 to 2.6) | 8.4 (8.0 to 9.0) | 16.4 (15.4 to 18.9) | 0.00 (0.00 to 0.00) |
| books_by_title | 90087 (89702 to 90372) | 2.8 (2.8 to 2.8) | 8.6 (8.3 to 9.3) | 16.7 (15.8 to 19.5) | 0.00 (0.00 to 0.00) |
| login | 45094 (44989 to 45124) | 129.1 (114.5 to 168.8) | 619.0 (409.5 to 976.0) | 966.3 (596.7 to 1281.4) | 0.00 (0.00 to 0.00) |
| create_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |
| return_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |

Throughput (requests per second): 339.8 (339.7 to 339.9)

Lendings answered 403 or 409 with a body (%): n/a. A 409 is an integrity or version conflict and is counted as an error in the tables; a 403 with a body is a business rule and is counted as served.

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 364 | 12.1 | 35.1 | 100 | 158 |
| lms-arq_books-db | 365 | 9.5 | 65.4 | 73 | 77 |
| lms-arq_lendings-db | 365 | 0.3 | 3.4 | 66 | 67 |
| lms-arq_lendings-mongo | 365 | 4.5 | 52.0 | 124 | 284 |
| lms-arq_lms-authnusers | 730 | 197.7 | 596.5 | 461 | 520 |
| lms-arq_lms-books | 730 | 15.4 | 90.7 | 514 | 580 |
| lms-arq_lms-gateway | 730 | 11.7 | 69.7 | 318 | 342 |
| lms-arq_lms-lendings | 730 | 1.4 | 42.7 | 484 | 530 |
| lms-arq_lms-library-process | 730 | 0.8 | 9.6 | 379 | 403 |
| lms-arq_lms-readers | 730 | 0.8 | 17.8 | 426 | 466 |
| lms-arq_monolith | 365 | 0.5 | 5.5 | 457 | 476 |
| lms-arq_monolith-db | 365 | 0.2 | 1.8 | 44 | 44 |
| lms-arq_process-db | 365 | 0.2 | 1.4 | 58 | 58 |
| lms-arq_rabbitmq | 365 | 10.9 | 142.2 | 149 | 223 |
| lms-arq_readers-db | 365 | 0.3 | 2.1 | 61 | 62 |
| lms-arq_users-db | 365 | 1.5 | 7.0 | 67 | 70 |

Total of the mean CPU % over the services: 267.8
