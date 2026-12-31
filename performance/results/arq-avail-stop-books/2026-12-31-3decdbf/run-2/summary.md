| path | before errors | outage errors | recovery errors | all errors |
|---|---|---|---|---|
| book_by_isbn | 0/4855 (0.00%) | 4946/5109 (96.81%) | 1120/28581 (3.92%) | 6066/38545 (15.74%) |
| books_by_title | 0/3762 (0.00%) | 3735/3853 (96.94%) | 852/20994 (4.06%) | 4587/28609 (16.03%) |
| create_lending | 2/1172 (0.17%) | 0/1320 (0.00%) | 0/6958 (0.00%) | 2/9450 (0.02%) |
| lending_by_number | 0/2519 (0.00%) | 0/2586 (0.00%) | 0/14037 (0.00%) | 0/19142 (0.00%) |
| all | 2/12308 (0.02%) | 8681/12868 (67.46%) | 1972/70570 (2.79%) | 10655/95746 (11.13%) |

Overall error rate: 10655/95746 (11.13%): NOT met (limit 1%)
Unrelated paths (lending_by_number, create_lending) error rate: 2/28592 (0.01%): met (limit 1%)

| scope | longest interval without success (s) | starts at | verdict |
|---|---|---|---|
| all paths | 0.150 | 2026-12-31T06:46:18.470742Z | met |
| unrelated paths | 0.152 | 2026-12-31T06:49:13.832251Z | met |

Convergence exit code: 1 (0 = every pending saga step completed)

    2026-12-31T06:46:16Z lent copies of 9781000000016 before = 0
    2026-12-31T06:46:16Z scale lms-arq_lms-books to 0
    2026-12-31T06:46:21Z lms-books stopped
    GET copies while lms-books is stopped -> 500
    2026-12-31T06:46:23Z POST /api/lendings while lms-books is stopped -> 201 2026/113
    2026-12-31T06:47:23Z scale lms-arq_lms-books to 2
    2026-12-31T06:47:36Z lent copies of 9781000000016 = 1 after 13 s
    2026-12-31T06:47:36Z PATCH /api/lendings/2026/113 (return)
    2026-12-31T06:47:37Z lent copies of 9781000000016 = 0 after 1 s
    2026-12-31T06:47:38Z evidence in /Users/diogo.carvalho/.local/share/opencode/worktree/040b2d/arqsoft-46/performance/results/arq-avail-stop-books/2026-12-31-3decdbf/run-2/convergence
