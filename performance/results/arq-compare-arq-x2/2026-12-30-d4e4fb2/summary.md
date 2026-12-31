# arq-compare-arq-x2/2026-12-30-d4e4fb2

Runs: 3. Warm-up requests are excluded. Values: median (min to max) over the runs.

## Hold at 1.5 × Y (120 s to 420 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 189475 (176245 to 197919) | 17.8 (13.6 to 21.8) | 6948.2 (4816.3 to 11502.2) | 17482.4 (14955.9 to 18438.3) | 7.17 (4.22 to 7.40) |
| book_by_isbn | 66203 (61640 to 68667) | 9.8 (7.5 to 11.7) | 69.9 (54.3 to 102.0) | 173.1 (165.0 to 323.0) | 0.00 (0.00 to 0.00) |
| books_by_title | 49238 (46250 to 52021) | 10.1 (7.9 to 12.1) | 70.0 (55.1 to 103.4) | 172.5 (165.4 to 330.6) | 0.00 (0.00 to 0.00) |
| login | 24971 (22210 to 25771) | 4083.8 (2078.2 to 9608.6) | 18174.2 (16724.9 to 20192.0) | 21383.9 (21071.9 to 27429.8) | 53.46 (32.71 to 55.76) |
| create_lending | 24646 (23148 to 25854) | 58.8 (39.9 to 64.7) | 316.1 (264.2 to 431.7) | 516.9 (491.2 to 922.3) | 0.83 (0.61 to 0.92) |
| return_lending | 24417 (22997 to 25606) | 22.8 (16.2 to 26.1) | 167.7 (133.8 to 263.6) | 332.4 (274.9 to 677.8) | 0.14 (0.11 to 0.16) |

Throughput (requests per second): 631.6 (587.5 to 659.7)

## Hold at 0.2 × Y (450 s to 750 s after the warm-up)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 27588 (27571 to 27655) | 2.8 (2.7 to 2.8) | 72.9 (72.2 to 73.1) | 79.6 (78.3 to 80.6) | 0.00 (0.00 to 0.00) |
| book_by_isbn | 9578 (9563 to 9760) | 2.2 (2.1 to 2.3) | 4.2 (4.0 to 4.5) | 7.8 (7.7 to 8.4) | 0.00 (0.00 to 0.00) |
| books_by_title | 7225 (7172 to 7250) | 2.3 (2.2 to 2.3) | 4.4 (4.1 to 4.4) | 7.4 (7.2 to 9.7) | 0.00 (0.00 to 0.00) |
| login | 3608 (3414 to 3614) | 72.0 (71.5 to 72.3) | 83.8 (80.2 to 84.2) | 102.6 (93.5 to 119.4) | 0.00 (0.00 to 0.00) |
| create_lending | 3589 (3574 to 3654) | 13.5 (12.5 to 13.8) | 20.4 (19.6 to 20.9) | 31.4 (28.6 to 34.5) | 0.00 (0.00 to 0.03) |
| return_lending | 3588 (3573 to 3652) | 3.2 (3.1 to 3.2) | 6.4 (6.2 to 6.4) | 10.3 (10.3 to 12.2) | 0.00 (0.00 to 0.00) |

Throughput (requests per second): 92.0 (91.9 to 92.2)

## Whole load phase (rise, peak, fall and low)

| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |
|---|---|---|---|---|---|
| all | 274664 (260139 to 283441) | 13.2 (10.5 to 15.4) | 3472.0 (2053.9 to 9462.0) | 16524.0 (13840.1 to 17419.5) | 5.33 (3.10 to 5.48) |
| book_by_isbn | 95899 (90698 to 98523) | 7.3 (5.9 to 8.5) | 55.8 (42.6 to 78.3) | 139.0 (120.2 to 258.5) | 0.00 (0.00 to 0.00) |
| books_by_title | 71823 (67837 to 74324) | 7.7 (6.2 to 8.9) | 55.9 (44.1 to 78.5) | 138.9 (126.6 to 266.2) | 0.00 (0.00 to 0.00) |
| login | 35736 (33770 to 36808) | 2033.8 (2010.4 to 6040.0) | 18271.0 (15208.3 to 18668.5) | 21383.6 (20578.8 to 26029.6) | 40.26 (23.32 to 41.43) |
| create_lending | 35729 (33999 to 37025) | 39.5 (29.7 to 44.1) | 272.2 (216.8 to 351.7) | 473.2 (437.2 to 800.1) | 0.64 (0.45 to 0.68) |
| return_lending | 35477 (33835 to 36761) | 16.5 (12.4 to 18.8) | 135.1 (101.4 to 201.4) | 294.9 (243.1 to 542.4) | 0.11 (0.09 to 0.11) |

Throughput (requests per second): 366.2 (346.8 to 377.9)

Lendings answered 403 or 409 with a body (%): 0.71 (0.48 to 0.71). A 409 is an integrity or version conflict and is counted as an error in the tables; a 403 with a body is a business rule and is counted as served.

| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |
|---|---|---|---|---|---|
| k6-arq-compare | 355 | 17.2 | 80.2 | 448 | 686 |
| lms-arq_books-db | 357 | 15.2 | 59.6 | 106 | 150 |
| lms-arq_lendings-db | 357 | 43.3 | 186.0 | 139 | 205 |
| lms-arq_lendings-mongo | 357 | 27.9 | 136.2 | 143 | 323 |
| lms-arq_lms-authnusers | 698 | 131.7 | 685.5 | 425 | 550 |
| lms-arq_lms-books | 714 | 21.6 | 91.8 | 542 | 637 |
| lms-arq_lms-gateway | 714 | 16.2 | 67.3 | 417 | 599 |
| lms-arq_lms-lendings | 714 | 35.0 | 104.6 | 612 | 769 |
| lms-arq_lms-library-process | 714 | 0.9 | 15.7 | 376 | 418 |
| lms-arq_lms-readers | 714 | 1.1 | 14.4 | 412 | 440 |
| lms-arq_monolith | 357 | 9.8 | 63.2 | 477 | 541 |
| lms-arq_monolith-db | 357 | 4.7 | 31.1 | 61 | 85 |
| lms-arq_process-db | 357 | 0.3 | 3.5 | 58 | 59 |
| lms-arq_rabbitmq | 357 | 22.1 | 118.7 | 222 | 392 |
| lms-arq_readers-db | 357 | 0.3 | 4.5 | 61 | 61 |
| lms-arq_users-db | 357 | 1.2 | 10.5 | 61 | 70 |

Total of the mean CPU % over the services: 348.4
