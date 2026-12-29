# P2 run log

## Timeline

- 2026-12-29: Orchestration started. Planning documents (`GLOSSARY.md`, `docs/P2-CONTEXT.md`, `docs/P2-ORCHESTRATION.md`) already on `origin/main` at `5300ff0`.
- 2026-12-29: Capacity check: Docker memory 26.5 GB (above 16 GB). No Swarm stack running on the local daemon.
- 2026-12-29: Jenkins (`lms-p2-jenkins`), stand-in host (`lms-p2-remote`) and Pact broker (`lms-p2-pact-broker`) are up.
- 2026-12-29: Spec check: every P2 issue has a `# Spec` comment except #37 (agent-drawn, plan §1 rule 11) and #67 (optional).
- 2026-12-29: Heartbeat automation `aut_2c303450b001JuD2kjbSig6Y7c` created (every 2 hours).
- 2026-12-29: Lane worktrees created under `~/.local/share/opencode/worktree/040b2d/` on branches `lane/odsoft-delivery`, `lane/odsoft-measure`, `lane/arqsoft`.
- 2026-12-29: Wave 1 dispatched: #53 (delivery lane), #48 (measurement lane), #33 (ARQSOFT lane).
- 2026-12-29: #33 merged (`e830ae2`) and closed. #34 dispatched.
- 2026-12-29: #48 merged (`2fd6cc8`) and closed. #61 dispatched.

## Issue status

| # | Lane | Status | Notes |
|---|---|---|---|
| 33 | arqsoft | closed | `661a2d3`, `docs/arqsoft/quality-scenarios.md` |
| 34 | arqsoft | in progress | |
| 48 | odsoft-measure | closed | `20793b8`, `b010d7a`, `677f612`; `docs/odsoft/protocol/README.md` |
| 61 | odsoft-measure | in progress (lock needed later) | |
| 53 | odsoft-delivery | in progress | |
| others | – | waiting for blockers | |

## Stand-in host lock queue

- Holder: #53 (Jenkins deploy evidence).
- Queue: #61 campaigns (Y on staging), #34 monolith Y if needed.

## Secrets created

- `SEED_PASSWORD`: `performance/.seed.env` (git-ignored, created on first campaign run).

## Decisions taken without the user

- #33: template field "PO agreement" replaced by "Rationale"; normal load = 0.5 × Y; unversioned paths count as `/api/v1`; QS-PERF-02 read p95 with writes ≤ 1.25 × without; driver ranking AVAIL > PERF > COMPAT > ELAST > API-LED; process APIs only for multi-service stories.
- #48: seed uses 5 genres (no genre API) and no lendings; request mix 80% by ISBN / 20% by title; raw k6 output gzipped; gap metric left to #62.

## Problems and workarounds

- The `implement` skill is not installed. Sub-agents proceed without it and follow the spec and plan directly.

## Needs human review

- #37 diagrams (when produced).
