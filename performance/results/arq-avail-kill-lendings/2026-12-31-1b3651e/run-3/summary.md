| path | before errors | outage errors | recovered errors | all errors |
|---|---|---|---|---|
| book_by_isbn | 0/4844 (0.00%) | 0/1280 (0.00%) | 0/13060 (0.00%) | 0/19184 (0.00%) |
| books_by_title | 0/3663 (0.00%) | 0/991 (0.00%) | 0/9838 (0.00%) | 0/14492 (0.00%) |
| create_lending | 5/1205 (0.41%) | 0/295 (0.00%) | 0/3233 (0.00%) | 5/4733 (0.11%) |
| lending_by_number | 0/2458 (0.00%) | 1/634 (0.16%) | 0/6500 (0.00%) | 1/9592 (0.01%) |
| all | 5/12170 (0.04%) | 1/3200 (0.03%) | 0/32631 (0.00%) | 6/48001 (0.01%) |

Overall error rate: 6/48001 (0.01%): met (limit 1%)
No unrelated paths selected

| scope | longest interval without success (s) | starts at | verdict |
|---|---|---|---|
| all paths | 0.039 | 2026-12-31T02:17:24.993530Z | met |
| unrelated paths | n/a | n/a | n/a |
2026-12-31T02:17:36.000Z phase recovered: 2 of 2 lms-lendings instances healthy after 16 s (limit 60 s)
