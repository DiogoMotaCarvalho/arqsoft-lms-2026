# Summary of continuity-ES-CONT-01-books/2026-12-30-3dedb8b

Scenario: update. Limits: errors <= 1%, longest gap without a success <= 5 s, full healthy instance count <= 60 s after the injection, rollback after >= 3 failed health checks.

| Run | Requests | Errors (%) | Errors after injection | Longest gap (s) | Gap start after injection (s) | Lowest healthy | Recovery (s) | Final update state | Image restored | Failing streak | Dropped iterations | Verdict |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| run-1 | 21001 | 0 | 0 | 0.132 | -9.988 | 2/2 | 57.801 | completed | true | 1 | 0 | pass |
| run-2 | 21001 | 0 | 0 | 0.153 | 163.449 | 2/2 | 53.032 | completed | true | 1 | 0 | pass |
| run-3 | 20999 | 0 | 0 | 0.412 | 100.703 | 2/2 | 59.547 | completed | true | 0 | 1 | pass |
