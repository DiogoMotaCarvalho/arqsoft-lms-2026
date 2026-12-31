| path | before errors | outage errors | recovered errors | all errors |
|---|---|---|---|---|
| book_by_isbn | 0/4800 (0.00%) | 0/1443 (0.00%) | 0/13038 (0.00%) | 0/19281 (0.00%) |
| books_by_title | 0/3623 (0.00%) | 0/944 (0.00%) | 0/9854 (0.00%) | 0/14421 (0.00%) |
| create_lending | 2/1235 (0.16%) | 0/347 (0.00%) | 0/3234 (0.00%) | 2/4816 (0.04%) |
| lending_by_number | 0/2331 (0.00%) | 1/666 (0.15%) | 0/6486 (0.00%) | 1/9483 (0.01%) |
| all | 2/11989 (0.02%) | 1/3400 (0.03%) | 0/32612 (0.00%) | 3/48001 (0.01%) |

Overall error rate: 3/48001 (0.01%): met (limit 1%)
No unrelated paths selected

| scope | longest interval without success (s) | starts at | verdict |
|---|---|---|---|
| all paths | 0.046 | 2026-12-31T02:11:48.359196Z | met |
| unrelated paths | n/a | n/a | n/a |
2026-12-31T02:13:01.000Z phase recovered: 2 of 2 lms-lendings instances healthy after 16 s (limit 60 s)
