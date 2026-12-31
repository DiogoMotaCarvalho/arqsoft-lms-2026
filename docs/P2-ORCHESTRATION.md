# P2 orchestration plan — handoff for the implementing agent

> **Audience:** the agent that starts after the grilling sessions and runs sub-agents in parallel
> with the `implement` skill, one per spec. The user is away. Work autonomously.
> **Read first:** `docs/P2-CONTEXT.md` (requirements, rubric, rules §8, decisions §9) and
> `GLOSSARY.md`. This file adds the execution plan and everything decided in the grilling sessions.
> **Deadline:** 2027-01-03. Today the plan was written on 2026-12-29.

---

## 1. Ground rules (non-negotiable)

1. **Only P2 issues.** Ignore every P1 issue (#7, #14, #15, #16, #23–#29, #31). Do not touch, close or reference them.
2. **No PO contact.** The group does not question the PO. All scenarios, Y and targets are criteria
   defined by the group, with a reason. **Never mention the PO, its absence or "assumed answers"
   in any document, ADR, report, commit or issue comment.** (`P2-CONTEXT.md` §8 rule 12.)
3. **Documents** are written in clear academic English: precise, impersonal, no filler, no
   marketing tone, no emoji, no "AI feel" (§8 rule 13).
4. **Specs live in issue comments.** The account used by agents (`Diogo-MotaCarvalho`) cannot edit
   issue bodies or labels created by `DiogoMotaCarvalho`. A grilled spec is the **latest comment
   starting with `# Spec`** on the issue. If the body and that comment disagree, the comment wins.
   Read it with `gh issue view <n> --comments`.
5. **Only implement issues that have a `# Spec` comment.** An issue without one is not grilled:
   skip it and list it in the final report. Do not invent its design.
6. **Git** (from the user's global rules):
   - Read `git log` and follow the commit message style (long, descriptive, imperative sentence
     listing what changed; see the last 20 commits).
   - Commit after each small working step. Sub-agents commit but **never push**. The orchestrator
     pushes once per spec after it is fully implemented and merged.
   - `git add` all code and config. Evidence files under `docs/**/raw/` are committed (they are
     evidence, not agent prose). Agent-written Markdown documentation follows the user's rule:
     commit it only when the spec explicitly lists it as a deliverable (all `docs/arqsoft/*`,
     `docs/odsoft/*`, `docs/adr/*` deliverables are deliverables, so commit them).
7. **Code style** follows `~/.config/opencode/AGENTS.md` (braces always, no guard clauses, no
   comments, constructor injection with Lombok `@RequiredArgsConstructor`, Mockito annotations in
   tests, newspaper ordering, follow the most common convention in the codebase).
8. **Code review:** when a sub-agent uses the `code-review` skill it must also load
   `review-extensions`.
9. **Evidence first.** Every claim needs code, config, logs or raw results with the commit SHA or
   image digest. A measured regression is acceptable if reported honestly. Missing
   implementation is not.
10. **Close an issue** only when every acceptance item of its spec has evidence. Comment on the
    issue with a short summary and the evidence paths before closing.
11. **#37 diagrams are agent work.** No `# Spec` comment exists; use the issue body and the #35 spec.
    Draw them in draw.io (`.drawio` source + exported `.png`) under `docs/arqsoft/views/`, following
    the style of `docs/p1/architecture/*.drawio`. Make them human-readable first: few elements per
    view, left-to-right flow, legend, labelled arrows (message name or HTTP path), consistent colours
    per layer (experience / process / system / legacy / infrastructure), no crossing lines where
    avoidable, readable at 100% zoom. Required views: C4 L1, C4 L2, C4 L3 for lms-lendings and
    lms-library-process, one sequence diagram per saga (#41, #42, #43, including compensation),
    event/data-flow view, deployment view (`lms-arq`, instances, broker, databases). Start after #35
    is done. **Do not close #37**: comment "Done by agent, needs human review" with the file list.
12. **Secrets are agent work.** Generate any missing secret (Jenkins `approver`/`developer`
    passwords, Unleash tokens, database and broker passwords, etc.) with `openssl rand`, store it
    only in git-ignored files (`infra/jenkins/.env`, `infra/stack/*.secrets.env`, `infra/stack/keys/`)
    or Jenkins credentials, and list **names and file locations only** (never values) in
    `docs/P2-RUN-LOG.md` under "Secrets created". Never commit or print a secret value.
13. **Never wait for the user.** Do not ask questions. When a decision is missing, choose the option
    most consistent with §2 and the rubric, record it in `docs/P2-RUN-LOG.md` under "Decisions taken
    without the user", and continue.

---

## 2. Decisions already taken (do not re-open)

| Topic | Decision |
|---|---|
| Service A / B (ODSOFT) | **A = lms-books**: automatic deploy to prod (rubric 3.1). **B = lms-authnusers**: notification + manual approval (rubric 3.2). Reason: an authentication fault locks out every user. |
| ARQSOFT baseline | The P1 `monolith/` at tag `p2-arqsoft-baseline` (created by #34). |
| ODSOFT baseline | The supplied services, 2 instances each, in staging. |
| Decomposition hypothesis | lms-books, lms-authnusers (supplied) + **lms-readers** + **lms-lendings** (extracted from the monolith). Notifications stay in the monolith as the not-yet-migrated part (Strangler Fig). #35 may refine it. |
| Book copy | New `BookCopy` in lms-books (copy id, isbn, status AVAILABLE/LENT/LOST). Lendings reference a copy; lms-lendings keeps a replica of copy availability. |
| Student ownership | diogo is the only author: #41, #42, #43, #55, #56, #59, #60. The two rollout strategies (#55, #56) differ, and the two release strategies (#59, #60) differ. |
| Y | Capacity knee: lowest constant rate where p95 > 500 ms or errors > 1%. ARQSOFT measures it on the monolith; ODSOFT on the supplied services in staging. |
| Peak profile | Rise to 1.5 × Y in 2 min, hold 5 min, fall to 0.2 × Y, hold 5 min. |
| Hot paths | lms-books `GET /api/books/{isbn}`, `GET /api/books?title=`; lms-authnusers `POST /api/public/login`; monolith/lendings `POST /api/lendings`. |
| Availability targets | Errors ≤ 1%; no gap > 5 s without success; back to full healthy instance count ≤ 60 s; rollback after 3 failed health checks. |
| Elasticity | Script-driven (Swarm has no autoscaler). Up when p95 > 500 ms for 1 min; down after 3 min below 0.5 × Y; minimum 2 instances in staging and prod. |
| Compatibility | Contract break fails CI before image publication. Additive changes pass. Removals/renames only in `/api/v2/...`; v1 keeps working. |
| Load tool | **k6** in a pinned Docker image. Scripts in `performance/load/` and `performance/resilience/`. |
| Procedure | Seeded fixed data (1,000 books, 200 authors, 20 genres, 500 readers, 2,000 lendings), 1 min warm-up not counted, 3 runs per campaign, median + min/max of p50/p95/p99, throughput, errors; `docker stats` every 5 s. |
| Raw results | `performance/results/<campaign>/<YYYY-MM-DD>-<short-sha>/`. |
| Known setup limit | k6 and the services share one machine (stand-in host). Compare results only with each other. |
| Hosting | Stand-in host over SSH (ADR 0002). #67 (real remote host) only if everything else is done. |
| ARQSOFT architecture | Experience: `lms-gateway` (Spring Cloud Gateway, Strangler routing, monolith paths unchanged as v1). Process: `lms-library-process` (saga orchestrator, own Postgres). System: lms-books (+ `BookCopy`), lms-authnusers, lms-readers, lms-lendings (+ MongoDB read model). Legacy: monolith keeps notifications. |
| Interactions | **All service-to-service traffic over RabbitMQ.** Checks are commands validated by the data owner (e.g. `SuspendLending` rejected when loans are active). HTTP only client → gateway → process/system APIs. Exchanges `lms.events` (topic) and `lms.commands` (direct); envelope `messageId`, `correlationId`, `type`, `version`, `occurredAt`, `payload`; DLQ after 3 retries. |
| Sagas | Orchestrated, explicit compensation. Process API waits ≤ 5 s → 200/409, else 202 + `/api/v1/operations/{id}`. |
| Outbox | Table in the same transaction + scheduled poller; idempotent consumers (`processed_message`). |
| ARQSOFT runtime | Separate Swarm stack `lms-arq` (`infra/stack/arqsoft.yml`) and `lms-mono` (`infra/stack/monolith.yml`). Do not touch the ODSOFT `lms.yml` for ARQSOFT. New services have no Jenkins pipeline. |
| ADRs | 0003 Strangler, 0004 decomposition + DB-per-service, 0005 broker + events, 0006 outbox, 0007 saga, 0008 CQRS + MongoDB, 0009 API-led. |
| Delivery (ODSOFT) | Pipelines continue on `main`: dev → smoke → staging → smoke → prod (A auto, B Mailpit email + Jenkins `input` for `release-approvers`, 30 min timeout). `lock('stand-in-host')` around deploys and campaigns. |
| Rollback | Swarm `failure_action: rollback`, `monitor: 30s`; pipeline detects `rollback_completed`. Failures are induced with demo patches under `docs/odsoft/ci/demo/`, never with test hooks in production code. |
| Feature flags | Unleash (self-hosted, own Postgres) per environment; flag `books.summary` on new `GET /api/books/{isbn}/summary` = dark launch + kill switch; flags as code via `infra/ci/flags.sh`. |
| CDC (ARQSOFT) | Pact JVM v4 message pacts + HTTP pacts, existing Pact broker. |
| Rollout | #55 = blue/green; #56 = canary (both diogo). Both on lms-books in prod behind **Traefik**. Traefik is the first deliverable of #55; #56 starts after it is merged. |
| Release | #59 = internal/beta; #60 = A/B (both diogo) (variants on `books.summary`). #58 = Unleash gradual rollout 10→25→50→100 with k6 validation and automatic revocation to 0%. |
| Stories | #41 genre MERGED soft-state then finalize; #42 `SuspendLending` → `CloseMembership` → `DisableUser`; #43 `CloseLendingAsLost` → `MarkCopyLost` → `BlockReader`. Compensations in each spec. |
| Experiments | #45 monolith ×1, ×2 vs `lms-arq` ×2; #46 kill lendings instance, stop lms-books, elasticity with #61's `scale.sh`; #40 three reports in MongoDB with staleness measured. |

---

## 3. Current state of the repository

- **Done (closed):** #49 CI pipeline (static analysis, unit, mutation gates), #50 contracts + `can-i-deploy`, #51/#63/#64 image build and GHCR publication, #52/#65/#66 environments as code on the stand-in host.
- `services/*/Jenkinsfile` stops after `Image verify` / `Record deployment`. **No deploy, smoke, approval, health-rollback stages exist yet.** No mail/notification is configured in `infra/jenkins/`.
- Deploy tooling: `infra/ci/deploy.sh <env> <sha>`, `infra/ci/stack-secrets.sh`, stack `infra/stack/lms.yml` + `infra/stack/env/{dev,staging,prod}.env`. Update policy is `start-first`, `parallelism: 1`.
- `performance/{load,resilience,results}` are empty. `docs/arqsoft/` is empty.
- ADRs: `docs/adr/0001`, `0002`. New ADRs continue the numbering.

---

## 4. Spec status

Update this table at the end of every grilling session and when an issue closes.

| # | Title (short) | Course | Grilled (spec comment) | Blocked by |
|---|---|---|---|---|
| 33 | Quality scenarios + ASR priority | ARQSOFT | **yes** | – |
| 48 | Evaluation scenarios + measurement protocol | ODSOFT | **yes** | – |
| 34 | Assess current architecture, baseline tag | ARQSOFT | **yes** | – |
| 35 | ADD iterations, decomposition | ARQSOFT | **yes** | 33, 34 |
| 36 | Pattern ADRs | ARQSOFT | **yes** | 35 |
| 37 | To-be views (diagrams, **agent draws, human reviews**) | ARQSOFT | see §1 rule 11 | 35 |
| 38 | Decomposition, Strangler routing, API-led | ARQSOFT | **yes** | 36 |
| 39 | Broker, domain events, outbox | ARQSOFT | **yes** | 38 |
| 40 | CQRS read model, polyglot | ARQSOFT | **yes** | 39 |
| 41 | Consolidate genre (diogo) | ARQSOFT | **yes** | 39 |
| 42 | Close membership (diogo) | ARQSOFT | **yes** | 39 |
| 43 | Lost copy (diogo) | ARQSOFT | **yes** | 39 |
| 44 | CDC for events and HTTP | ARQSOFT | **yes** | 39 |
| 45 | Load: monolith vs microservices | ARQSOFT | **yes** | 34, 38 |
| 46 | Availability + elasticity experiments | ARQSOFT | **yes** | 38 |
| 47 | Traceability matrix + consistency | ARQSOFT | **yes** | 37, 41–46 |
| 53 | Smoke tests, auto prod for A, approval gate for B | ODSOFT | **yes** | – (50, 52 done) |
| 54 | Prod health checks + automatic rollback | ODSOFT | **yes** | 53 |
| 55 | Rollout strategy (diogo) | ODSOFT | **yes** | 54 |
| 56 | Rollout strategy (diogo) | ODSOFT | **yes** | 54 |
| 57 | Feature flags: dark launch + kill switch | ODSOFT | **yes** | 53 |
| 58 | Progressive exposure + automatic revocation | ODSOFT | **yes** | 55, 57 |
| 59 | Release strategy (diogo) | ODSOFT | **yes** | 57 |
| 60 | Release strategy (diogo) | ODSOFT | **yes** | 57 |
| 61 | Load campaigns + scaling scripts | ODSOFT | **yes** | 48, 52 |
| 62 | Continuity campaigns | ODSOFT | **yes** | 48, 54 |
| 67 | Real remote host (**optional, last**) | ODSOFT | parked decisions in body | – |

---

## 5. Execution plan

### 5.1 Lanes and worktrees

Run three lanes in separate git worktrees so that sub-agents do not collide. Create each with
`tools.opencode.worktree_create`. Merge a lane into `main` only when its spec is complete and the
build is green; resolve conflicts in the orchestrator, never in a sub-agent.

| Lane | Worktree | Touches | Issues |
|---|---|---|---|
| **ODSOFT delivery** | `odsoft-delivery` | `services/*/Jenkinsfile`, `infra/**`, `docs/odsoft/**` | 53, 54, 55, 56, 57, 58, 59, 60 |
| **ODSOFT measurement** | `odsoft-measure` | `performance/**`, `docs/odsoft/protocol/**`, `infra/ci/scale*.sh` | 48, 61, 62 |
| **ARQSOFT** | `arqsoft` | `monolith/**`, new `services/lms-readers`, `services/lms-lendings`, gateway, `docs/arqsoft/**`, `docs/adr/**` | 33, 34–47 |

Shared hot spots (one owner at a time, orchestrator merges): `infra/stack/lms.yml`,
`infra/stack/env/*.env`, `GLOSSARY.md`, `docs/P2-CONTEXT.md`, `docs/adr/` numbering. Allocate ADR
numbers in the orchestrator before dispatch.

Inside a lane, independent issues of the same wave may run as parallel sub-agents in **child
worktrees** of the lane, merged back into the lane by the orchestrator.

### 5.2 Waves

```mermaid
flowchart LR
  subgraph W1[Wave 1]
    o53[#53] 
    m48[#48]
    a33[#33] --> a34[#34]
  end
  subgraph W2[Wave 2]
    o54[#54]
    o57[#57]
    m61[#61]
    a35[#35] --> a36[#36]
  end
  subgraph W3[Wave 3]
    o55[#55] & o56[#56] & o59[#59] & o60[#60]
    m62[#62]
    a38[#38] --> a39[#39]
  end
  subgraph W4[Wave 4]
    o58[#58]
    a40[#40] & a41[#41] & a42[#42] & a43[#43] & a44[#44] & a45[#45] & a46[#46]
  end
  subgraph W5[Wave 5]
    a47[#47]
    r67[#67 optional]
  end
  W1 --> W2 --> W3 --> W4 --> W5
```

Rules:
- Start an issue as soon as **all** its blockers are closed **and** it has a spec. Do not wait for
  the whole wave.
- #37 runs in the ARQSOFT lane after #35, in parallel with #36 (§1 rule 11). #47 cites its files.
- Priority when time is short (rubric weight per effort): #53 → #54 → #61 → #62 → #57 →
  #55/#56 → #59/#60 → #58 for ODSOFT; #33 → #34 → #35 → #36 → #38 → #39 → #41/#42/#43 → #44 →
  #45 → #46 → #40 → #47 for ARQSOFT.
- Jenkins and the stand-in host are **shared** resources. Only one campaign or deploy test runs
  on the stand-in host at a time. Serialize #61, #62, #45, #46 runs and any deploy evidence.

### 5.3 Sub-agent prompt template

Every sub-agent prompt must include:
1. The issue number and the instruction to read its `# Spec` comment, `docs/P2-CONTEXT.md`,
   `GLOSSARY.md` and this file.
2. Its worktree path and the files it may touch (from §5.1).
3. Rules from §1 (no PO mention, academic English, commit-no-push, code style, evidence).
4. "Load the `implement` skill. Commit after each small working step. Do not push. When done,
   report: commits, evidence paths, acceptance items met, items not met and why."

### 5.4 Final report

When all possible work is done, push, then write a summary for the user: issues closed, issues
open with reason, evidence index, any decision a sub-agent had to make that was not in a spec
(these need the user's review).
