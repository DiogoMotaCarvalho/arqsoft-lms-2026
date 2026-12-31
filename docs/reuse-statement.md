# Cross-Course Reuse Statement

Author: Diogo Carvalho (sole author of the Project 2 work in ARQSOFT and ODSOFT).

## 1. Purpose

The C1 complement (Objectives and responsibilities, section "Autonomy and starting points") states: "Students taking both may reuse compatible code, tests and measurements, identifying versions and authorship. Each course assesses its own objectives and evidence; no deliverable from the other course is a prerequisite." This document lists every artefact used as evidence in both courses, with its version (commit SHA, tag or result folder) and its author.

All Project 2 commits cited below have the git author `Diogo-MotaCarvalho`. The command `git log --format='%an' <sha>` confirms each attribution. Artefacts supplied as starting points have other authors, which section 2 identifies.

## 2. Supplied Starting Points

These artefacts were not produced in Project 2. Both courses build on them.

| Artefact | Path | Version | Author | ARQSOFT use | ODSOFT use |
|---|---|---|---|---|---|
| Project 1 monolith | `monolith/` | Moved in `fc0227f`; tags `p2-supplied-baseline` (`a38c73a`) and `p2-arqsoft-baseline` (`6a3b13c`) | Project 1 group (git authors before `fc0227f`: rmfranca, Eduardo Silva, Gonçalo, alvarenga, Diogo-MotaCarvalho, Henrique Saade, Ricardo Costa) | Baseline of the load comparison (`docs/arqsoft/performance.md` §1) and legacy instance in `lms-arq` (`infra/stack/arqsoft.yml`) | Not deployed by the ODSOFT pipelines |
| lms-books starting point | `services/lms-books/` | Subtree import `0985a34` of upstream commit `53be580` | Nuno Silva (all upstream commits) | Service of `lms-arq` (`services/lms-gateway/scripts/arq-stack.sh` builds it from `services/lms-books`) | Service delivered by the ODSOFT pipeline (`infra/stack/lms.yml`) |
| lms-authnusers starting point | `services/lms-authnusers/` | Subtree import `a38c73a` of upstream commit `baec33b` | Nuno Silva | Service of `lms-arq` | Service delivered by the ODSOFT pipeline |

## 3. Project 2 Artefacts Used in Both Courses

| Artefact | Path | Version | Author | ARQSOFT use | ODSOFT use |
|---|---|---|---|---|---|
| lms-books and lms-authnusers changes | `services/lms-books/`, `services/lms-authnusers/` | Commits after the import up to `4570ea3` (`git log -- services/lms-books`) | Diogo-MotaCarvalho | Same source tree built into the `lms-arq` images | Same source tree built, tested and released by the pipelines |
| k6 shared library and seed | `performance/load/lib.js`, `performance/load/seed.js` | Created in `20793b8`; `lib.js` last changed in `da7da89` | Diogo-MotaCarvalho | Data set and ISBN/title generator of the comparison (`docs/arqsoft/performance.md` §2.1; `performance/load/arq-compare/compare.js` imports `lib.js`) and of `docs/arqsoft/availability-elasticity.md` | Measurement protocol workloads (`docs/odsoft/protocol/README.md`) |
| Campaign summary and knee scripts | `performance/summarize.sh`, `performance/knee.sh`, `performance/resources.sh` | Created in `b010d7a` and `5820803`; `knee.sh` last changed in `4c82ca9` | Diogo-MotaCarvalho | Summaries and knee values cited in `docs/arqsoft/performance.md`, `docs/arqsoft/assessment.md` and `docs/arqsoft/traceability.md` | ODSOFT load campaigns (`docs/odsoft/load/README.md`) |
| Contract test runner | `infra/contracts/` | Created in `77b31af`, last changed in `e3963c7` | Diogo-MotaCarvalho | Publication and verification of the ARQSOFT pacts (`infra/contracts/arq-pacts.sh`, cited in `docs/arqsoft/contracts.md` and `docs/arqsoft/traceability.md`) | Same Pact broker used by the pipeline contract stage (`docs/odsoft/contracts/README.md`, evidence added in `c3629e4`) |
| Continuity result ES-CONT-01 | `performance/results/continuity-ES-CONT-01-books/2026-12-30-3dedb8b/` | Raw results added in `265d39c`; scripts in `performance/resilience/continuity/` (created in `da7da89`) | Diogo-MotaCarvalho | Cited only as related evidence for gap G1 of QS-AVAIL-02 (`docs/arqsoft/traceability.md`, rows QS-AVAIL-02 and G1); it does not replace an `lms-arq` experiment | Primary evidence of the continuity campaign (`docs/odsoft/continuity/README.md`) |
| Stand-in host decisions | `docs/adr/0001-single-swarm-host-for-all-environments.md`, `docs/adr/0002-stand-in-host-instead-of-a-remote-host.md` | As committed on the branch | Diogo-MotaCarvalho | Host of every ARQSOFT experiment (`docs/arqsoft/performance.md` §2.1 cites ADR 0002) | Host of the dev, staging and production environments |

## 4. Course Independence

| Rule of C1 | How the repository respects it |
|---|---|
| Each course assesses its own evidence | ARQSOFT results are under `performance/results/arq-*`; ODSOFT results are under `performance/results/ES-*`, `Y-STEP-*` and `continuity-*`. The stacks are separate: `lms-arq` (`infra/stack/arqsoft.yml`), `lms-mono` (`infra/stack/monolith.yml`) and the ODSOFT stack (`infra/stack/lms.yml`). |
| No deliverable of the other course is a prerequisite | The single ODSOFT result cited in ARQSOFT (ES-CONT-01) is marked as related evidence; ARQSOFT gap G1 stays open (`docs/arqsoft/traceability.md`). ODSOFT documents do not depend on ARQSOFT results; `docs/odsoft/continuity/README.md` mentions `lms-arq` only as a background load on the host. |
| Shared runs do not interfere | Only one stack runs during a campaign (`docs/odsoft/protocol/README.md`, step 1 of the run procedure; `docs/arqsoft/performance.md` §1). |
