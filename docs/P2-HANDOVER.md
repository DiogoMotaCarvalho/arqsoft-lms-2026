# P2 handover (paused 2026-12-30 ~10:30 UTC)

Read this first when resuming, then `docs/P2-ORCHESTRATION.md` and `docs/P2-RUN-LOG.md`.

## State

- `origin/main` holds all merged work. Closed P2 issues: 33, 36, 38–44, 48, 53–62. Every ODSOFT issue except optional #67 is closed.
- Open: #34, #35, #37 (human review, never close), #45, #46, #47, #67 (optional, start only if everything else is closed).
- Heartbeat automation `aut_2c303450b001JuD2kjbSig6Y7c` was deleted at the pause. Recreate it on resume (every 2 hours, same prompt as in the original instructions).
- Nothing runs on the machine: `lms-mono` and `lms-arq` stacks removed; ODSOFT stacks on the stand-in host (`lms-p2-remote`) were removed for #45 exclusivity. Jenkins, Pact broker, Mailpit and `lms-p2-remote` containers stay up.

## #45 (in progress, worktree `~/.local/share/opencode/worktree/040b2d/arqsoft-45`, branch `child/45`, not pushed)

- Phase 1 merged in main. Phase 2 commits on `child/45`: `6f53d28` (knee steps to 1,200 it/s), `79b0cab`, `0491520` (redeploy and reseed before every run), `802c6e6` (raw results).
- `arq-compare-mono-x1-knee`: runs 1–2 complete, run 3 incomplete (stopped). **Rerun this campaign.**
- `arq-compare-mono-x2-knee`: complete. Knee per run 400, not reached, not reached → Y not reached in every run; validate as #61 did (achieved vs target rate, dropped iterations, k6 CPU).
- Remaining: `mono-x1-knee` (rerun), `arq-x2-knee`, then peak campaigns `mono-x1`, `mono-x2`, `arq-x2`, `arq-x2` with `MIX=reads`, using Y = median knee of `mono-x1-knee`; then `report.sh`, Y into `quality-scenarios.md` §1.2 and `assessment.md` §3.2, #45 cells in `traceability.md`. Commands in `docs/arqsoft/performance.md` and `performance/load/arq-compare/run.sh`.
- Resume by sending the #45 sub-agent (session `ses_d3bda8141ffepDxe2ZLgct9zWZ`) back, or a new `general` agent with this section. It needs the machine exclusively (no ODSOFT stacks).

## After #45 (in order, each needs the machine exclusively)

1. #46: `Y=<lms-arq Y from #45> performance/resilience/arq-avail/{kill-instance,stop-books,elasticity}.sh` with lms-arq deployed (`services/lms-gateway/scripts/arq-stack.sh deploy`), ~30 min. Fill `docs/arqsoft/availability-elasticity.md`.
2. #34: database stop experiment (`performance/resilience/arq-baseline-db-stop/db-stop.sh`, RATE = 0.5 × Y), cite Y from #45, fill `assessment.md` §3.2/§6.2.
3. #35: iteration 6 in `docs/arqsoft/add.md` from #45/#46/#40 results.
4. #47: replace remaining "pending" cells in `docs/arqsoft/traceability.md`; run `python3 docs/arqsoft/raw/check_traceability.py HEAD`.
5. Merge `child/45` (and any new child) into main, push, comment and close #34, #35, #45, #46, #47 when every acceptance item has evidence.
6. Final report section in `docs/P2-RUN-LOG.md` (see original instructions §5), delete the heartbeat, remove finished worktrees, push.

## Practical notes

- Builds: `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`, `-s ~/.m2/settings-central.xml`, run wrappers with `sh mvnw`. Spotless ratchet does not work in linked worktrees.
- Pushing service code under `services/lms-books` or `services/lms-authnusers` triggers both pipelines (deploys to the stand-in host); docs-only pushes do not.
- Keep k6 raw output compressed; stop below 15 GB free disk. The user allows clearing `~/Library/Caches/JetBrains` only.
- Docker Desktop recovery used before: force-kill `com.docker.backend`, `open -a Docker`; for the stand-in host, remove `/var/run/docker.pid` (now automatic in `infra/remote/entrypoint.sh`).
