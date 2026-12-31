| path | before errors | outage errors | recovery errors | all errors |
|---|---|---|---|---|
| book_by_isbn | 0/4944 (0.00%) | 4970/5144 (96.62%) | 1189/28420 (4.18%) | 6159/38508 (15.99%) |
| books_by_title | 0/3677 (0.00%) | 3688/3791 (97.28%) | 815/21413 (3.81%) | 4503/28881 (15.59%) |
| create_lending | 0/1285 (0.00%) | 0/1401 (0.00%) | 0/7030 (0.00%) | 0/9716 (0.00%) |
| lending_by_number | 0/2434 (0.00%) | 0/2526 (0.00%) | 0/13677 (0.00%) | 0/18637 (0.00%) |
| all | 0/12340 (0.00%) | 8658/12862 (67.31%) | 2004/70540 (2.84%) | 10662/95742 (11.14%) |

Overall error rate: 10662/95742 (11.14%): NOT met (limit 1%)
Unrelated paths (lending_by_number, create_lending) error rate: 0/28353 (0.00%): met (limit 1%)

| scope | longest interval without success (s) | starts at | verdict |
|---|---|---|---|
| all paths | 0.181 | 2026-12-31T06:37:10.629442Z | met |
| unrelated paths | 0.181 | 2026-12-31T06:37:10.629442Z | met |

Convergence exit code: 1 (0 = every pending saga step completed)

    2026-12-31T06:37:07Z lent copies of 9781000000016 before = 0
    2026-12-31T06:37:08Z scale lms-arq_lms-books to 0
    2026-12-31T06:37:13Z lms-books stopped
    GET copies while lms-books is stopped -> 500
    2026-12-31T06:37:15Z POST /api/lendings while lms-books is stopped -> 201 2026/112
    2026-12-31T06:38:15Z scale lms-arq_lms-books to 2
    2026-12-31T06:38:29Z lent copies of 9781000000016 = 1 after 14 s
    2026-12-31T06:38:29Z PATCH /api/lendings/2026/112 (return)
    2026-12-31T06:38:30Z lent copies of 9781000000016 = 0 after 1 s
    2026-12-31T06:38:31Z evidence in /Users/diogo.carvalho/.local/share/opencode/worktree/040b2d/arqsoft-46/performance/results/arq-avail-stop-books/2026-12-31-3decdbf/run-1/convergence
