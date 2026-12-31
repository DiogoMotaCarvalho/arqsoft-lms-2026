# Project 2 — Context for AI Agents (ARQSOFT + ODSOFT, 2026–2027)

> **Read this file before you plan, design, implement, test or document any Project 2 (P2) work.**
> It consolidates six source documents. When this file and a source disagree, the source wins —
> flag the conflict to the user. Known conflicts are listed in §9.

## 0. Sources

| # | File (in `~/Downloads`) | Course | Content |
|---|---|---|---|
| S1 | `ARQSOFT 2026-2027 Project 2 for Students.pdf` | ARQSOFT | P2 statement (+ P1 recap) |
| S2 | `ODSOFT 2026-2027 Project 2 for Students.pdf` | ODSOFT | P2 statement (+ P1 recap) |
| S3 | `C1 Objectives and responsibilities.pdf` | Both | Responsibility split between the courses |
| S4 | `C2 Architecturally Significant Requirements.pdf` | Both | ASR list and their meaning per course |
| S5 | `ARQSOFT 2026-2027 Evaluation Criteria.xlsx` | ARQSOFT | Principles, P1 + P2 rubric and grid |
| S6 | `ODSOFT 2026-2027 Evaluation Criteria.xlsx` | ODSOFT | Principles, P1 + P2 rubric and grid |

Rubric text in S5/S6 is in Portuguese; it is translated/paraphrased here.

---

## 1. Big picture

- **System:** Library Management System (LMS), a Spring Boot REST backend (Books, Genres, Authors,
  Readers, Lendings). In P1 it gained configurable bibliographic sources (Google Books, Open Library),
  reader notifications (email, SMS, webhook) and Standard/Adaptive lending policies. **All P1
  capabilities and the Lending Policy Specification v1.0 remain applicable in P2.**
- **P2 driver:** the organization expects occasional demand peaks. Selected capabilities must scale
  and evolve independently. The current architecture must be assessed for **bottlenecks, failure
  propagation and limits to independent deployment**.
- **Starting point (S3):** both courses start from **two supplied functional microservices**,
  imported with full history (tag `p2-supplied-baseline`):
  - `services/lms-books` — books, authors, genres (from `bitbucket.org/nunopsilva/lms-books`, commit `53be580`)
  - `services/lms-authnusers` — authentication, users (from `bitbucket.org/nunopsilva/lms-authnusers`, commit `baec33b`)
  - `monolith/` — our P1 LMS. It still holds **readers, lendings and notifications**, which no
    supplied service covers. ARQSOFT extracts them into new services (needed by the P2 user stories).
  - The "monolith / Strangler Fig / >= 3 services" wording exists only in the ARQSOFT xlsx
    "Grelha P2" sheet, not in the 2026 statements, C1 or C2. Confirm with faculty (see §9).
- **Two courses, two lenses on the same system:**

```mermaid
flowchart LR
    PO[Product Owner] -->|students elicit quality scenarios| QS[Quality scenarios]
    QS --> ARQ[ARQSOFT: architecture evolution via ADD]
    QS --> ODS[ODSOFT: delivery, operation, repeatable testing]
    ARQ --> E1[ASR → alternatives → decisions → views → code → bounded experiments]
    ODS --> E2[Pipelines, IaC, contracts in CI, measurement protocol, automated campaigns]
```

- **Deadline (both):** **2027-01-03**. Groups of 2 (3 exceptionally, if faculty accepts).
  Assessment: individual, synchronous, face-to-face. Weight 100% of P2.
- P1 second evaluation (optional) is delivered with P2 (weight 30% of P1 if it happens).

---

## 2. ARQSOFT P2 requirements (S1)

### 2.1 Goal
Re-engineer the LMS to improve **availability, performance, scalability and elasticity** while
**preserving existing functionality and configurability**.

### 2.2 Non-functional requirements
1. Improve availability.
2. Increase performance by **25% under high demand** (> Y requests/period). *Y is not given — elicit from PO.*
3. Use hardware **parsimoniously** according to runtime demand; peaks > Y are **rare** (→ elasticity, scale down).
4. API clients must **not be affected** by API changes, except in extreme cases (→ backward compatibility, consumer contracts).
5. Adhere to the company **SOA strategy of API-led connectivity** (constraint; typically System / Process / Experience API layers).

Method: **apply ADD** to the relevant ASR and to quality scenarios **elicited from the PO by the
students**; document alternatives and decisions; **evaluate the implemented architecture with
representative evidence**.

### 2.3 Functional requirements (per student)

| Student | User story | Invariants to preserve |
|---|---|---|
| A | Librarian **consolidates a redundant genre into another existing genre** in a single request. | Catalogue classifications and readers' interests remain consistent (interpretation: all references move to the target genre). |
| B | Librarian **closes a reader's membership and disables the user account** in a single request. | Verify **no active loans**; close membership; disable account; **preserve loan history**. |
| C | Librarian **reports loss of a book copy** tied to an **active loan** in a single request, so that the loan, inventory and reader's standing are updated consistently. | Close loan with a **"lost" outcome**; mark copy **lost / unavailable**; **block reader** from new loans; history keeps reader–loan–lost book link. |

Notes for agents:
- The statement assigns one story to each of three students: A (genre consolidation), B (membership
  closure) and C (lost copy). Groups have two students (three exceptionally). In this group
  only diogo took part, so diogo implements stories A, B and C (§9).
- Each story spans several aggregates/services (Genre+Book+Reader; Reader+User+Lending;
  Lending+Book/Copy+Reader). In a microservice split this is a **distributed transaction** →
  strong candidates for **Saga + Outbox + Domain Events** (see §4.3).
- "Single request" = one API call from the client; internal coordination may be async.

---

## 3. ODSOFT P2 requirements (S2)

### 3.1 Context, problem, goal
- LMS uses a distributed architecture; **two functional microservices** are supplied. Students may
  extend functionality where needed. Each application evolves independently in code and deployment
  → risk of **interface/integration problems** and **coupled releases**.
- Delivery must be verified across **dev, staging and production**, including **service updates**
  and **recovery from health-check failures**.
- Evidence needed: how code and deployment changes affect **performance, availability and resource
  use under varying demand**.
- **No architectural re-engineering is required** in ODSOFT.
- **Goal:** independent deployability and releasability of every application.

### 3.2 Non-functional requirements
1. +25% performance under high demand (> Y requests/period).
2. Parsimonious hardware use; peaks are rare.
3. Each application keeps (or improves) deployability/releasability **without downtime**.
4. **Independent deployment** of each application must be possible.
5. Adopt **Development, Staging and Production** environments.
6. **Automatic rollback** of a production service to the previous version when the configured
   **health-check failure policy** triggers.
7. Evaluate **service continuity** during a service update and during **controlled partial failures
   with defined scope and duration**.

### 3.3 Functional (pipeline) requirements
- Every application service: **≥ 2 concurrent instances in production** and **≥ 2 separate
  concurrent instances in staging**.
- **Service A:** the user who triggered the pipeline receives an **email (or other notification)
  with the link to the deployed (non-production) service** to **accept or reject promotion** to the
  next environment. *(See conflict in §9.)*

### 3.4 Technology constraints (from ODSOFT P1, still in force)
- **Maven** for build and dependencies.
- **Jenkins** for CI/CD.
- On-premises virtual servers are provided; other VMs/cloud allowed if requirements are met.
- Rubric implies **Docker** (Dockerfile, Compose or Swarm stack, container registry, remote Docker
  server) and **Pact or equivalent** for contracts.

---

## 4. Shared complements

### 4.1 C1 — Objectives and responsibilities (S3)

- Students elicit and refine **their own quality scenarios by questioning the PO**. Completed
  scenarios are **not** supplied.
- A student taking only one course must be able to finish it alone. Students taking both **may
  reuse compatible code, tests and measurements**, **identifying versions and authorship**. No
  deliverable from one course is a prerequisite for the other.

| Activity | ARQSOFT | ODSOFT |
|---|---|---|
| ASR & quality scenarios | Identify and prioritize architectural drivers; elicit/refine scenarios with PO. | Elicit/refine **evaluation** scenarios with PO for the supplied system; no architectural analysis. |
| Architecture & ADD | Design, justify, implement and evaluate decisions, **including deployment**. | Not required; operate and test the supplied solution. |
| Consumer contracts | Develop and run consumer tests, verify relevant providers; explain interface compatibility. | Develop and run consumer tests and provider verification; **integrate compatibility checks in CI/CD**. |
| Measurement protocol | Bounded experiment sufficient for each selected architectural claim. Full protocol desirable, not required. | Define and justify a **complete, repeatable protocol before campaigns**. |
| Load & performance | Representative **baseline vs changed** evidence for selected decisions. Systematic campaigns optional. | **Systematic automated campaigns**, repeated measurements, operational analysis. |
| Availability & recovery | Representative bounded failure/update experiments for selected decisions. | **Automated, repeatable** failure, recovery, update and rollback campaigns. |
| Elasticity | Analyze tactics; demonstrate effects with a representative rise **and fall** in demand. | Automate rising and falling load; observe scaling and **resource release**. |
| Evidence & interpretation | Architectural causes, trade-offs, risks, limits; **revisit ADD decisions**. | Operational effects, repeatability, pipeline reliability, measurement limits. |

**Expected evidence**
- **ARQSOFT:** traceability ASR/scenarios → alternatives → decisions → views → implementation →
  representative evaluation. Includes consumer contract tests, **baseline and changed versions**,
  experiment conditions, observations and architectural interpretation. **Rationale without
  implementation evidence is insufficient.** ODSOFT campaigns are not required.
- **ODSOFT:** versioned pipelines and infrastructure config, consumer + provider contract checks,
  measurement protocol, automated campaign definitions, **raw results**, summaries and operational
  interpretation. Dev/staging/prod, independent service delivery, acceptance notification and
  health-triggered rollback remain mandatory.

**Assessment boundaries**
- Graded on method quality, correct execution, traceable evidence and critical interpretation.
- A **measured regression or inconclusive result is acceptable** if accurately reported and
  explained. It does **not** excuse missing implementation, unexecuted experiments, broken contract
  checks or missing pipeline capabilities.
- Existing assessment weights and individual assessment arrangements remain unchanged (the S5/S6
  grids stay authoritative).
- **The 25% gain and absolute fault resilience are NOT grading thresholds.**

### 4.2 C2 — Architecturally Significant Requirements (S4)

| ID | Type | Concern | ARQSOFT | ODSOFT |
|---|---|---|---|---|
| ASR-PERF | Quality attribute | Performance & scalability | Identify bottlenecks; justify and evaluate architectural/deployment decisions for perf/scalability. | Define and automate repeatable load tests; compare throughput, latency, errors, resource use across code or deployment configs. |
| ASR-AVAIL | Quality attribute | Availability | Analyze failure propagation, redundancy, recovery; evaluate effects of decisions. | Automate controlled failure, update, recovery, rollback tests; measure continuity, degradation, recovery. |
| ASR-ELAST | Quality attribute | Elasticity & resource economy | Justify capacity-adjustment tactics; evaluate as demand rises and falls, incl. infra overhead. | Automate varying-load campaigns; observe scaling, reaction time, resource consumption and release **within the available infrastructure**. |
| ASR-COMPAT | Quality attribute | Consumer compatibility | Justify interface compatibility and independent evolution; consumer-driven contract tests + provider verification. | CDC tests + provider verification; integrate in CI/CD and **gate delivery steps**. |
| ASR-API-LED | Constraint | SOA with API-led connectivity | Explain, implement and evaluate trade-offs. | Operate/test the supplied APIs; verify contracts and delivery behavior; no redesign. |

- No concern implies a universal numeric improvement or unconditional availability.
- **Preserve existing functionality and business invariants.**
- **Eliciting scenarios:** identify missing info, question the PO, document agreed scenarios and
  assumptions. Separate **business expectations** from **experimental conditions** and
  **implementation choices**. Clarify context, expected behavior, priorities and measurable criteria
  **before** evaluating.

Questions to ask the PO (starting list): value of **Y** and the period; what "high demand" looks
like (shape, duration, frequency); latency/throughput targets and percentile; which endpoints are
hot; availability target and acceptable degradation; max recovery time; acceptable cost/idle
capacity; scale-down delay; which consumers exist and which API changes count as "extreme cases";
data consistency tolerance (eventual vs strong) for the three user stories.

### 4.3 Quality-attribute scenario template (use for every scenario)

| Field | Content |
|---|---|
| ID / ASR | e.g. `QS-PERF-01` → ASR-PERF |
| Source | Who/what generates the stimulus |
| Stimulus | e.g. > Y req/period on `GET /api/books` |
| Artifact | Service(s)/component(s) |
| Environment | Normal / peak / degraded / during deploy |
| Response | Expected system behavior |
| Response measure | Measurable criterion agreed with PO |
| PO agreement | Date + question/answer reference |
| Assumptions | Experimental conditions kept separate |

---

## 5. ARQSOFT P2 evaluation (S5)

### 5.1 Principles (apply to both courses)
- **Assessment for learning** — feedback guides improvement.
- **Evidence-based** — delivered artifacts and results are the starting point.
- **Demonstrated competence** — design/develop, critically analyze, evaluate alternatives, justify
  decisions and trade-offs, propose improvements.
- **Non-compensatory** — artifact quality does not compensate missing competence; a good
  explanation does not compensate missing evidence. **Both are required.**
- **Individual responsibility** — group artifacts, individual grade.
- **GenAI encouraged** — the student owns the result and must analyze, validate, justify and improve it.

### 5.2 Common level scale (both courses, P1 and P2)

| Level | Score /20 | Descriptor |
|---|---|---|
| 0 | 0 | No relevant technical evidence OR no competence in the essentials of the subcriterion. **Mandatory zero, regardless of the apparent quality of the artefact.** |
| 1 | 2–5 | Very limited evidence, serious flaws, weak justification. |
| 2 | 6–9 | Partial evidence, relevant limitations, incomplete justification. |
| 3 | 10–13 | Sufficient evidence, adequate in essentials, main decisions justified, identifiable limits. |
| 4 | 14–17 | Solid, consistent, autonomous; evaluates alternatives and trade-offs; proposes improvements. |
| 5 | 18–20 | Comprehensive, rigorous; critically evaluates results and consequences; acknowledges limits and conditions of applicability. |

### 5.3 ARQSOFT P2 grid ("Grelha P2")

Scores per subcriterion are 0–100 (rubric level score × 5). The spreadsheet computes:

- `Design = 0.4·s1.1 + 0.4·s1.2 + 0.4·s1.3` (0–120); `Implementation = 0.3·(s2.1 + s2.2 + s2.3 + s2.4)` (0–120);
- `Total = 0.6·min(Design, 100) + 0.6·min(Implementation, 100)` (0–120);
- `Grade = min(Total · 20 / 100, 20)`.

Each subcriterion is therefore worth **24% (design) or 18% (implementation) of the grade** below the
caps. Each block absorbs up to 20 points of shortfall, and the total absorbs another 20%. Design and
implementation weigh equally. The non-compensatory principle (§5.1) still applies: a level-0
subcriterion is not rescued by the caps in the oral assessment.

| # | Criterion | Weight in sheet | Evidence expected |
|---|---|---|---|
| **1** | **Design** | **0.6 × min(Σ, 100)** | |
| 1.1 | Alignment with business requirements | 0.4 | Key business capabilities supported by microservices; justification of **progressive migration scope**. |
| 1.2 | ADD-driven design, visual models & alternatives | 0.4 | Technical memos showing systematic ADD; **C4/UML** diagrams of service decomposition, **events, data flows, dependencies**; alternatives with pros/cons and rationale. |
| 1.3 | Adoption of microservices patterns | 0.4 | Explicit use + justification of **Strangler Fig, Events (Domain Events in the design requirements), Messaging via broker, CQRS, Database-per-Service, Polyglot persistence, Outbox, Saga**. |
| **2** | **Implementation** | **0.6 × min(Σ, 100)** | |
| 2.1 | Implementation reflects design decisions & patterns | 0.3 | Code realizing decomposition, messaging, patterns, data handling. |
| 2.2 | Implementation of functional requirements | 0.3 | Code + demo of features in the migration scope (§2.3). |
| 2.3 | Validation of event-driven interactions via **CDC** | 0.3 | Consumer-Driven Contract tests proving services produce/consume events/messages per agreed contracts, **without full system integration**. |
| 2.4 | Performance / load testing | 0.3 | Load tests, **comparison with the monolith** (a level-3 condition), multiple instances under comparable conditions; analysis and limits **regardless of gain**. |

**Design requirements listed in the grid:**
- **Domain segregation: ≥ 3 collaborating microservices** (e.g. Books, Readers, Lendings).
- **Deployment scalability:** multiple instances per service (VMs or containers).
- **Patterns to adopt:** Strangler Fig, CQRS, Database-per-Service, Polyglot persistence, Messaging
  through a message broker (e.g. **RabbitMQ**), Outbox, Domain Events, Saga.

**Assessment notes:** justify design choices and the **progressive migration** approach — **full
feature replication is not required**. Documentation (technical memos, diagrams, test examples) is a
key part of the evaluation.

### 5.4 ARQSOFT P2 level-5 hints per subcriterion
- **1.1** Critical analysis of architecture–business alignment and of the progressive migration strategy.
- **1.2** Rigorous, critical ADD that evaluates and improves the architecture.
- **1.3** Shows suitability, complementarity, limits and trade-offs of each pattern (not just "used it").
- **2.1** Rigorous implementation + critical analysis + justified improvement proposals.
- **2.2** Rigorous FRs + critical analysis of the solution and its limits.
- **2.3** Rigorous validation + critical analysis of adequacy, coverage and limits of the CDCs.
- **2.4** Rigorous, critical evaluation of perf and scalability; conclusions and limits acknowledged.

### 5.5 Mapping ARQSOFT tasks to rubric

| Task | Rubric |
|---|---|
| Quality scenarios from PO, prioritized drivers | 1.1, 1.2 |
| ADD iterations log (drivers → concepts → decomposition → evaluation) | 1.2 |
| ADRs with ≥ 1 alternative each, pros/cons, revisit conditions | 1.2, 1.3 |
| C4 L1/L2/L3 + sequence diagrams (sagas, events, data flow), deployment view | 1.2 |
| Strangler Fig migration plan (what moves first, routing via gateway/facade) | 1.1, 1.3 |
| ≥ 3 services, DB per service, polyglot store, broker, outbox, saga, CQRS read model | 1.3, 2.1 |
| Implement the three user stories end-to-end | 2.2 |
| Message/event CDC (e.g. Pact message pacts or Spring Cloud Contract messaging) | 2.3 |
| Baseline (monolith) vs changed (microservices, N instances) load tests, same conditions | 2.4 |
| API-led layers (experience/process/system), backward-compatible API | ASR-API-LED, ASR-COMPAT |
| Bounded availability & elasticity experiments (rise and fall) | ASR-AVAIL, ASR-ELAST |
| Traceability table ASR → scenario → ADR → view → code → test → result | C1 expected evidence |

---

## 6. ODSOFT P2 evaluation (S6)

Rubric scale is the common 0–20 scale (§5.2); the P2 grid uses 0–100 (**multiply rubric score by 5**).
Each block score is the weighted mean of its subcriteria (`Σ relative·score / Σ relative`, 0–100).
`Total = 0.10·B1 + 0.20·B2 + 0.45·B3 + 0.45·B4` (max 120); `Grade = min(20, Total · 20 / 100)`.
The relative weights of block 1 sum to 100, of block 2 to 100, of block 3 to **150** and of block 4
to 100. The "Eff." column gives the effective share of the grade (relative / block sum × global).

### 6.1 ODSOFT P2 grid

| # | Criterion | Global | Relative (Eff.) | Evidence expected |
|---|---|---|---|---|
| **1** | **Continuous Integration** | **10%** | | Pipeline runs, reports, traceability, justification. |
| 1.1 | Static analysis in CI | | 1.67 (0.17%) | Versioned rules, reports, justified progression (quality gate), **including a failed verification**. |
| 1.2 | Automated unit tests in CI (≥ 2 classes) | | 1.67 (0.17%) | Reports for ≥ 2 classes, isolated assertions, commit id, handling of failed tests. |
| 1.3 | Automated mutation tests in CI (domain classes) | | 1.67 (0.17%) | PIT reports, scope, surviving mutants, interpretation. |
| 1.4 | **Consumer-driven contract tests + provider verification** | | **60 (6%)** | Consumer-generated contracts (Pact or equivalent), provider verification in CI, identified versions, **detected incompatibility blocks progression**. |
| 1.5 | Automated build of a **versioned container image** | | 35 (3.5%) | Build logs, runnable image, tag/digest linked to the commit. |
| **2** | **Provisioning & hosting as code** | **20%** | | Recreate environment; justify provisioning/hosting. |
| 2.1 | Environment provisioning & hosting config as code | | 70 (14%) | Dockerfile, Compose or **Swarm stack**; recreated services, networks, volumes, parameters; secrets justified. |
| 2.2 | Image publication to a registry | | 30 (6%) | Push logs, tag/digest in registry, **pull of the same image**, credentials protected. |
| **3** | **Rollout / Deployment** | **45%** | Σ 150 | Deployment changes running instances and versions. Explain and justify decisions. |
| 3.1 | Automatic deployment of **service A** to production | | 10 (3%) | Promotion without manual steps, image version, post-deploy checks in prod. |
| 3.2 | **Service B** deployment after **notification + manual approval** | | 25 (7.5%) | Notification, approval gate, blocked before approval, traceable decision; behavior on **reject / timeout**. |
| 3.3 | **System** deployment to a **remote Docker server** | | 25 (7.5%) | Identified remote host, running services, remote endpoint, deployed version verified. |
| 3.4 | **Load tests in staging** | | 30 (9%) | Versioned load profile, data, staging run, latency/throughput/errors, acceptance criteria. |
| 3.5 | **Scaling via scripts** based on load-test results | | 20 (6%) | Justified decision, versioned script, replicas before/after, **new measurement**. |
| 3.6 | Smoke tests in dev and staging | | 5 (1.5%) | Essential checks in both envs; failure blocks progression. |
| 3.7 | Health checks in production | | 5 (1.5%) | Healthy/unhealthy states, failure detection, configured operational response (→ auto-rollback). |
| 3.8 | **≥ 1 rollout strategy per student**: canary or blue/green (rolling update only for groups of 3) | | 30 (9%) | **Individual contribution identified**; version transition, validation, recovery. |
| **4** | **Exposure / Release** | **45%** | Σ 100 | Release controls user exposure **separately from deployment**. Explain and justify decisions. |
| 4.1 | Progressive exposure, no observed interruption | | 20 (9%) | Traffic/audience steps; requests, errors, availability measured before/during/after. |
| 4.2 | **Automatic release revocation** when validation tests detect problems | | 30 (13.5%) | Induced failure, automatic withdrawal/restore of safe version, verified outcome. |
| 4.3 | **Dark launch and kill switch** | | 20 (9%) | Dark launch without public exposure; kill switch **without redeploy** (feature flags); states verified. |
| 4.4 | **≥ 1 release strategy per student**: internal/beta, gradual or A/B | | 30 (13.5%) | **Individual contribution**; audience inclusion/exclusion, variant config, metrics, interpreted results. |

> The relative weights of block 1 sum exactly to 100 (3 × 1.67 + 60 + 35). Criteria 1.4 and 1.5
> carry almost all of block 1. The largest single items of the ODSOFT grade are 2.1 (14%), 4.2 and
> 4.4 (13.5% each).

### 6.2 ODSOFT P2 level-5 hints (from rubric)
- **1.1** Reproducible pass and fail cases; alternatives; false positives analyzed.
- **1.2** Reproducible pass and fail in ≥ 2 classes; isolation, effectiveness, cost.
- **1.3** Reproducible mutation runs in CI; equivalent mutants, exclusions, cost, metric limits; before/after.
- **1.4** Reproducible, traceable consumer–provider verification; **incompatible contract detected and blocks**; version management.
- **1.5** Validated image + traceability; compare alternatives (base image, layers, size, security).
- **2.1** Reproducible recreation; compare provisioning/hosting alternatives; validate recovery.
- **2.2** Reproducible publish → pull → use; version/access policies; tag-overwrite risk.
- **3.1** Reproducible automatic deploy incl. controlled failures and recovery.
- **3.2** Full notify → decide → deploy flow; **reject and no-response** validated; attempts to bypass the gate.
- **3.3** Reproducible remote deploy; version check; compare hosting alternatives.
- **3.4** Reproducible representative load tests; bottlenecks, variability.
- **3.5** Scaling decision reproducible and validated by new measurements; adverse effects.
- **3.6** Smoke tests detect relevant failures in dev and staging.
- **3.7** Reproducible failure detection; trade-off speed/reliability/cost; undetected failures acknowledged.
- **3.8** Rollout with reproducible runs and recovery; **individual mastery**.
- **4.1** Reproducible progressive exposure with no observed interruption under tested conditions.
- **4.2** Reproducible automatic revocation; false alarms; recovery failure analysis.
- **4.3** Both mechanisms with verifiable states; risk of accidental exposure; flag retirement.
- **4.4** Strategy evaluated with metrics; bias and limits of conclusions.

### 6.3 ODSOFT task checklist

- [ ] Jenkinsfile per service (independent pipelines), versioned.
- [ ] Stages: checkout → build (Maven) → static analysis gate → unit tests → PIT mutation → CDC (consumer publish / provider verify, `can-i-deploy`-like gate) → Docker image build (tag = commit SHA) → push to registry.
- [ ] IaC: Dockerfile(s), Compose / Swarm stack per environment (dev, staging, prod), networks, volumes, secrets.
- [ ] Dev deploy + smoke tests → staging deploy (≥ 2 instances) + smoke + load tests → prod (≥ 2 instances).
- [ ] Service A: notification email with staging link; approve/reject gate with timeout. *(see §9)*
- [ ] Remote Docker host deployment, verified version.
- [ ] Health checks in prod; **automatic rollback** to previous version on failure policy.
- [ ] Scaling script driven by load-test results; before/after replicas and re-measurement.
- [ ] Rollout strategy per student (canary / blue-green).
- [ ] Release strategy per student (beta / gradual / A/B); feature flags; dark launch; kill switch.
- [ ] Automatic revocation on failing release validation.
- [ ] Measurement protocol written **before** campaigns; automated campaigns; raw results stored; summaries; interpretation.
- [ ] Continuity measurement during updates and **controlled partial failures** (scope + duration).

---

## 7. P1 recap (still relevant)

### 7.1 ARQSOFT P1 (S1) — still applicable functionality
- Bibliographic info from **Google Books and Open Library** (different data models/subsets),
  selectable at setup time (one or many), extensible with limited impact.
- Reader notifications via **email, SMS, webhook** (single or combined), selectable at setup,
  extensible.
- Lending policies per **Lending Policy Specification v1.0** (Standard/Adaptive), external params at
  setup, **policy selected at runtime per lending/renewal request**, extensible.
- Testing levels: opaque-box classes, transparent-box domain classes, mutation, component
  (controller + service + {domain, repository, gateways}), system. Quality over quantity.

ARQSOFT P1 grid weights: C1 design 40% (C1.1 7, C1.2 11, C1.3 11, C1.4 11), C2 implementation 40%
(C2.1 20, C2.2 20), C3 tests 25% (5 × 5), C4 traceability/consistency 15% (7.5 + 7.5); total 120%.

### 7.2 ODSOFT P1 (S2) — process baseline
Assess as-is process; design to-be; Jenkins pipeline with build, static analysis, tests, coverage,
mutation, reports, artifacts, deploy to multiple environments; improve test suite; compare initial
vs improved process with metrics. ODSOFT P1 grid: C1 pipeline 45%, C2 tests 35%, C3 critical
analysis 25%, C4 consistency/traceability 15%.

P1 second evaluation (optional) is submitted with P2: ARQSOFT 30% / ODSOFT 30% weight.

---

## 8. Cross-cutting rules for agents

1. **Evidence first.** Every claim needs code, config, logs, reports or measurements, with
   **identified versions (commit SHA / image tag)**.
2. **Every decision → ADR** with context, drivers, **≥ 1 alternative**, pros/cons, consequences,
   residual risks, conditions to revisit.
3. **Baseline vs changed.** Measure before changing. Same hardware, data, load profile. Keep raw results.
4. **Report regressions honestly**; they are admissible if explained.
5. **Rise and fall.** Elasticity evidence must show scale-up **and** scale-down / resource release.
6. **Contracts gate delivery.** A broken contract must stop the pipeline; show one failing example.
7. **Individual contributions** must be identifiable (author per strategy, per user story, per ADR).
8. **Preserve P1 behavior** and business invariants (lending policy, notifications, bibliographic sources).
9. **Externalize configuration**; no code edits to change parameters.
10. **Traceability matrix**: ASR → scenario → ADR → view → code → test → result, bidirectional.
11. **Reuse across courses** is allowed; state version and author.
12. **No PO contact (agent-only note).** The group does not question the PO. Quality scenarios,
    Y and targets are group-defined evaluation criteria, derived from measurement and the statement
    text, each with a stated reason. **Never mention the PO, its absence or "assumed PO answers" in
    any report, ADR, scenario or protocol.** Present criteria as chosen by the group.
13. **Documents are written in clear academic English**: precise, impersonal, no filler, no
    marketing tone, no emoji, no lists where a sentence works better.

---

## 9. Known conflicts and open questions

| # | Issue | Sources | Action |
|---|---|---|---|
| 1 | Statement: **service A** gets the approval email. Rubric: **A = automatic to prod**, **B = notification + manual approval**. | S2 §1.4.2 vs S6 3.1/3.2 | Ask faculty. Safe option: A auto-deploys; B (or both) uses the notify+approve gate. |
| 2 | ARQSOFT P2 grid asks for **comparison with the monolith** and **≥ 3 microservices** + many patterns; C1 says the start point is **two supplied microservices**. | S5 vs S3 | Confirm baseline (monolith vs supplied services) and required number of services. |
| 3 | ARQSOFT stories are assigned to Students A, B and C (one each); groups have two students. | S1 §1.3.2 | Decide which member owns which story. |
| 4 | **Y** (requests/period) is undefined. | S1, S2 | Elicit from PO; record as scenario. |
| 5 | (Withdrawn: the ODSOFT 1.x relative weights sum to 100 and are consistent.) | S6 | — |
| 6 | 25% gain is stated as NFR but **not a grading threshold**. | S1/S2 vs S3 | Measure and explain; do not fake. |
| 7 | Rolling update is only admitted as rollout strategy for **groups of three**. | S6 3.8 | Groups of 2: use canary or blue/green. |
| 8 | Rule 12 of §8 replaces the scenario elicitation required by S1 §1.3.1, S3 and S4 with group-defined criteria. | S1, S3, S4 vs §8 | The sources win; confirm with faculty how elicitation evidence is expected. |

**Resolved by the group (grilling of #33 and #48, 2026-12-29):**

| # | Decision |
|---|---|
| 1 | Rubric wins. **Service A = lms-books** (automatic to prod). **Service B = lms-authnusers** (notification + approval). |
| 2 | ARQSOFT baseline = the P1 `monolith/`, tagged. Decomposition hypothesis: lms-books, lms-authnusers, new **lms-readers**, new **lms-lendings**; notifications stay in the monolith as the not-yet-migrated part. #35 may revise. Note: the monolith has no book-copy concept; #43 needs one. |
| 3 | diogo is the only author: #41 (Student A story), #42 (Student B story) and #43 (Student C story). |
| 4 | Y = capacity knee of the baseline (p95 > 500 ms or errors > 1%). ODSOFT measures its own Y on the supplied services in staging. |
| — | Load tool: **k6** in a container. 3 runs per campaign, 1 min warm-up, median and min/max. |
