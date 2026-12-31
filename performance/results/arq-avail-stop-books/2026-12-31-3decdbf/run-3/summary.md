| path | before errors | outage errors | recovery errors | all errors |
|---|---|---|---|---|
| book_by_isbn | 0/4928 (0.00%) | 5121/5352 (95.68%) | 1028/27833 (3.69%) | 6149/38113 (16.13%) |
| books_by_title | 0/3642 (0.00%) | 3857/4054 (95.14%) | 697/21222 (3.28%) | 4554/28918 (15.75%) |
| create_lending | 4/1282 (0.31%) | 0/1318 (0.00%) | 0/7050 (0.00%) | 4/9650 (0.04%) |
| lending_by_number | 0/2487 (0.00%) | 0/2625 (0.00%) | 0/13954 (0.00%) | 0/19066 (0.00%) |
| all | 4/12339 (0.03%) | 8978/13349 (67.26%) | 1725/70059 (2.46%) | 10707/95747 (11.18%) |

Overall error rate: 10707/95747 (11.18%): NOT met (limit 1%)
Unrelated paths (lending_by_number, create_lending) error rate: 4/28716 (0.01%): met (limit 1%)

| scope | longest interval without success (s) | starts at | verdict |
|---|---|---|---|
| all paths | 0.239 | 2026-12-31T06:55:29.592833Z | met |
| unrelated paths | 0.239 | 2026-12-31T06:55:29.592833Z | met |

Convergence exit code: 1 (0 = every pending saga step completed)

    2026-12-31T06:55:25Z lent copies of 9781000000016 before = 0
    2026-12-31T06:55:25Z scale lms-arq_lms-books to 0
    2026-12-31T06:55:30Z lms-books stopped
    GET copies while lms-books is stopped -> 500
    2026-12-31T06:55:33Z POST /api/lendings while lms-books is stopped -> 201 2026/114
    2026-12-31T06:56:33Z scale lms-arq_lms-books to 2
    2026-12-31T06:56:45Z lent copies of 9781000000016 = 1 after 12 s
    2026-12-31T06:56:45Z PATCH /api/lendings/2026/114 (return)
    2026-12-31T06:56:46Z lent copies of 9781000000016 = 0 after 1 s
    2026-12-31T06:56:47Z evidence in /Users/diogo.carvalho/.local/share/opencode/worktree/040b2d/arqsoft-46/performance/results/arq-avail-stop-books/2026-12-31-3decdbf/run-3/convergence
