# Summary of continuity-ES-CONT-03-books/2026-12-30-3dedb8b

Scenario: rollback. Limits: errors <= 1%, longest gap without a success <= 5 s, full healthy instance count <= 60 s after the injection, rollback after >= 3 failed health checks.

| Run | Requests | Errors (%) | Errors after injection | Longest gap (s) | Gap start after injection (s) | Lowest healthy | Recovery (s) | Final update state | Image restored | Failing streak | Dropped iterations | Verdict |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| run-1 | 29401 | 0 | 0 | 0.061 | -32.701 | 2/2 | 120.192 | rollback_completed | true | 3 | 0 | pass |
| run-2 | 29401 | 0 | 0 | 0.067 | 39.688 | 2/2 | 120.173 | rollback_completed | true | 3 | 0 | pass |
| run-3 | 29401 | 0 | 0 | 0.059 | 178.762 | 2/2 | 233.186 | rollback_completed | true | 3 | 0 | pass |
