# Summary of continuity-ES-CONT-02-books/2026-12-30-3dedb8b

Scenario: kill. Limits: errors <= 1%, longest gap without a success <= 5 s, full healthy instance count <= 60 s after the injection, rollback after >= 3 failed health checks.

| Run | Requests | Errors (%) | Errors after injection | Longest gap (s) | Gap start after injection (s) | Lowest healthy | Recovery (s) | Final update state | Image restored | Failing streak | Dropped iterations | Verdict |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| run-1 | 21000 | 0.01 | 2 | 0.052 | -46.035 | 1/2 | 18.621 | completed | true | 1 | 0 | pass |
| run-2 | 21000 | 0 | 1 | 0.071 | 53.192 | 1/2 | 17.986 | completed | true | 1 | 0 | pass |
| run-3 | 21001 | 0.01 | 2 | 0.05 | -0.332 | 1/2 | 19.531 | completed | true | 1 | 0 | pass |
