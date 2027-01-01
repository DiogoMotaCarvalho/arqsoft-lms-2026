# P2 handover (updated 2026-12-31 evening)

Read this first, then `review/improvement-plan.md`, `review/criteria-plan.md`, `docs/P2-RUN-LOG.md` (incl. "Final report"), `docs/P2-ORCHESTRATION.md`, `docs/P2-CONTEXT.md` (aligned with the original sources in `1941116`) and `~/.config/opencode/AGENTS.md`.

## State

- 24 P2 issues closed. Open: #37 (human review, never close), #67 (the student handles Azure himself; do not touch).
- `review/` is a git-ignored review pack for the student (task files, evaluation criteria, needs-grilling, source comparison, `sources/*.txt` = original statements and rubrics, the source of truth). Never commit it.
- Student decisions: diogo is the sole author (henrique did not participate); no PO contact happened and that loss is accepted (no invented elicitation).

## Running work

- A fleet orchestrator sub-agent (session `ses_d32a8a579ffe3sgONTkxyyk0TB`) runs:
  - Fleet 1, improvements U1–U8 (`review/improvement-plan.md`): fixers A–E in worktrees under `~/.local/share/opencode/worktree/p2fleet/`, integration branch `improve/p2`, then a separate Verifier. `main` changes only after a pass.
  - Fleet 2, criteria K1–K7 (`review/criteria-plan.md`): P1 items now on non-conflicting files, P2 after fleet 1 is merged, K7 (review pack update) last.
- Heartbeat automation `aut_2cd5760f7001J2JIkQIGfVQpuu` (every 3 hours) checks the fleet. Delete it when all work ends.
- Fleet launcher scripts and prompts: `/private/var/folders/mz/8qwxysl53gd7gtkn1fchpk640000gp/T/opencode/p2/`.

## Rules that still apply

- Only the Verifier runs load or failure experiments, exclusively, one at a time, with hard timeouts.
- Disk must stay above 15 GB. Allowed clean-up: `~/Library/Caches/JetBrains`; unused `lms-*` build images, dangling images, build cache; anonymous volumes and `lms-arq_*`/`lms-mono_*` volumes. Never remove named volumes of other projects (supabase `engreq_2627_G01`) or images of other projects that cannot be pulled again (`fair-amap`, `video-retrieval-api`, `sca-service`, `rcp-tombstone-manager-topology`, `spcs-discovery-topology`).
- Docs-only pushes are safe; pushes under `services/lms-books` or `services/lms-authnusers` trigger the ODSOFT pipelines.
- Stop starting new work on 2027-01-02 18:00 UTC; deadline 2027-01-03.

## When the fleet reports

1. Check U1–U8 verdicts and evidence; make sure `main` is pushed and the related issues (#35, #45, #46, #47, #61) have improvement comments.
2. Make sure K1–K7 are done and `review/` is updated.
3. Update the "Final report" of `docs/P2-RUN-LOG.md`, delete the heartbeat, remove the fleet worktrees, push.
4. Tell the student what still needs him (#37 review, #67 Azure, anything not met).

## Fleet result (2027-01-01)

1. U1, U6, U7, U8 met; U2, U3, U4, U5 not met but improved (see "Final report" of `docs/P2-RUN-LOG.md`). `main` is pushed; #35, #45, #46, #47, #61 have improvement comments.
2. K1–K7 done; `review/` is updated (local only).
3. Final report updated; heartbeat deleted; fleet worktrees and branches removed.
4. Needs the student: ADR 0011 (accept or revert), #37 review, #67 Azure, the items in `review/needs-grilling.md`.
