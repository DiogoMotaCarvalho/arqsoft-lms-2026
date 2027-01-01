# arq-compare-arq-x2-reads-improved/2027-01-01-99223ea

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

## Hold at 1.5 × Y (120 s to 420 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 179991 (179989 to 180013) | 0.7 (0.7 to 0.7) | 2.6 (2.6 to 2.7) | 4.3 (4.3 to 4.9) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 84839 (84660 to 84902) | 0.7 (0.7 to 0.7) | 1.7 (1.7 to 1.8) | 3.6 (3.5 to 4.1) | 0.00 (0.00 to 0.00) |
| books_by_title | 63372 (63248 to 63632) | 0.7 (0.7 to 0.7) | 2.0 (2.0 to 2.0) | 3.7 (3.7 to 4.2) | 0.00 (0.00 to 0.00) |
| login | 31839 (31542 to 31959) | 2.2 (2.2 to 2.2) | 3.3 (3.3 to 3.4) | 7.1 (7.1 to 8.2) | 0.00 (0.00 to 0.00) |
| create_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |
| return_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |

Throughput (requests per second): 600.0 (600.0 to 600.0)

## Hold at 0.2 × Y (450 s to 750 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 23999 (23999 to 24000) | 2.4 (2.4 to 2.4) | 5.4 (5.3 to 5.4) | 12.2 (12.2 to 13.3) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 11296 (11246 to 11324) | 2.0 (2.0 to 2.1) | 4.2 (4.2 to 4.3) | 5.9 (5.8 to 6.2) | 0.00 (0.00 to 0.00) |
| books_by_title | 8440 (8355 to 8454) | 2.2 (2.2 to 2.3) | 4.6 (4.5 to 4.7) | 6.6 (6.3 to 6.8) | 0.00 (0.00 to 0.00) |
| login | 4313 (4222 to 4348) | 4.1 (4.0 to 4.1) | 11.1 (9.8 to 11.2) | 83.3 (82.4 to 84.2) | 0.00 (0.00 to 0.00) |
| create_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |
| return_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |

Throughput (requests per second): 80.0 (80.0 to 80.0)

## Whole load phase (rise, peak, fall and low)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 254995 (254992 to 255000) | 0.9 (0.9 to 0.9) | 3.5 (3.5 to 3.5) | 6.2 (6.2 to 6.5) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 120129 (120109 to 120191) | 0.7 (0.7 to 0.7) | 2.7 (2.6 to 2.7) | 4.8 (4.7 to 5.0) | 0.00 (0.00 to 0.00) |
| books_by_title | 89678 (89580 to 90060) | 0.8 (0.8 to 0.8) | 3.0 (2.9 to 3.0) | 5.2 (5.1 to 5.2) | 0.00 (0.00 to 0.00) |
| login | 45208 (44749 to 45283) | 2.4 (2.4 to 2.4) | 5.3 (5.2 to 5.3) | 11.7 (11.7 to 12.1) | 0.00 (0.00 to 0.00) |
| create_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |
| return_lending | 0 (0 to 0) | n/a | n/a | n/a | n/a |

Throughput (requests per second): 340.0 (340.0 to 340.0)

Lendings answered 403 or 409 with a body (%): n/a. A 409 is an integrity or version conflict and is counted as an error in the tables; a 403 with a body is a business rule and is counted as served.

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 368 | 9.7 | 47.3 | 71 | 101 |
| lms-arq_books-db | 369 | 1.9 | 6.2 | 68 | 69 |
| lms-arq_lendings-db | 369 | 0.3 | 5.3 | 66 | 67 |
| lms-arq_lendings-mongo | 369 | 3.1 | 76.0 | 107 | 270 |
| lms-arq_lms-authnusers | 738 | 10.0 | 78.1 | 475 | 520 |
| lms-arq_lms-books | 738 | 8.3 | 75.1 | 536 | 594 |
| lms-arq_lms-gateway | 738 | 8.1 | 45.7 | 324 | 368 |
| lms-arq_lms-lendings | 738 | 1.4 | 38.6 | 496 | 560 |
| lms-arq_lms-library-process | 738 | 0.8 | 13.7 | 369 | 381 |
| lms-arq_lms-readers | 738 | 1.0 | 51.0 | 417 | 440 |
| lms-arq_monolith | 369 | 0.5 | 15.3 | 442 | 474 |
| lms-arq_monolith-db | 369 | 0.2 | 2.7 | 44 | 44 |
| lms-arq_process-db | 369 | 0.2 | 1.6 | 58 | 58 |
| lms-arq_rabbitmq | 369 | 6.4 | 93.5 | 147 | 204 |
| lms-arq_readers-db | 369 | 0.3 | 4.2 | 61 | 62 |
| lms-arq_users-db | 369 | 1.1 | 6.4 | 62 | 64 |

Total of the mean CPU % over the services: 53.2
