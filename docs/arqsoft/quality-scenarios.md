# Quality Scenarios and Architectural Drivers

This document turns the qualitative non-functional requirements of the ARQSOFT Project 2 statement into measurable quality scenarios. Each scenario has a stable identifier that architectural decision records, views, tests and results cite. All numeric criteria are evaluation criteria defined by the author; each one has a stated reason. Values that depend on measurement are expressed through the symbol Y and are calibrated after the first baseline run.

Code references point to commit `8d18b0e` unless stated otherwise.

## 1. Scope and Reference Decisions

### 1.1 Baseline

The baseline is the Project 1 monolith (`monolith/`) at the git tag `p2-arqsoft-baseline`, created by issue #34. The monolith is the baseline because rubric criterion 2.4 requires a comparison of the microservice architecture with the monolith under comparable conditions. Every relative criterion in this document (for example, "1.25 × the baseline value") refers to measurements of this tag on the same host, data set and load profile.

### 1.2 Definition of Y and High Demand

The statement requires a 25% performance gain "under high demand (above Y requests per period)" but does not give Y. The author defines Y as follows.

> **Y** is the capacity knee of the baseline: the lowest constant request rate, in requests per second, at which the 95th percentile latency exceeds 500 ms or the error rate exceeds 1%, measured with the k6 setup of issue #48 on the hot paths of §1.4.

The step profile, scripts and result table of the baseline measurement are in `docs/arqsoft/assessment.md` §6. The value of Y used by the experiments is the median knee of the `mono-x1-knee` campaign of #45 (`docs/arqsoft/performance.md` §2.3), measured on the protocol data set and expressed in k6 iterations per second. Measured value of Y: **400 iterations per second** (about 460 requests per second with `MIX=full`), the knee of each of the three runs of `mono-x1-knee` on the monolith `p2-arqsoft-baseline` (`6a3b13c`), raw results in `performance/results/arq-compare-mono-x1-knee/2026-12-30-6a3b13c/summary.md`. At 400 iterations per second the latency stays low (p95 77–78 ms); the error limit is exceeded by 409 answers of the monolith lending path (1.69–1.76%). The latency-only knee is 600 iterations per second.

**High demand** is any constant or ramped load above Y. Y is a symbol until issues #34 and #45 measure it; the measured value, the commit SHA and the raw results are then recorded in the results of #45 and referenced here.

The thresholds have the following reasons. A latency limit of 500 ms at p95 is a common upper bound for interactive web requests and lies well above the expected single-request latency of the hot paths, so that it marks saturation rather than normal variance. An error rate of 1% separates saturation errors (timeouts, rejected connections, HTTP 5xx) from isolated transient failures. The knee is measured, not chosen, so that Y reflects the real capacity of the baseline host rather than an arbitrary number. The measurement procedure (k6 in a container, three runs per campaign, one minute of warm-up, median with minimum and maximum) is shared with ODSOFT and defined in #48.

### 1.3 Peak Profile

The statement describes peaks above Y as rare. The author defines one peak profile, shared with ODSOFT, that every performance and elasticity experiment uses.

| Phase | Target rate | Duration | Purpose |
|---|---|---|---|
| Rise | 0 → 1.5 × Y | 2 min | Exercises scale-up reaction time |
| Hold peak | 1.5 × Y | 5 min | Measures steady-state latency, throughput and errors under high demand |
| Fall | 1.5 × Y → 0.2 × Y | ramp within the next phase | Exercises scale-down |
| Hold low | 0.2 × Y | 5 min | Measures resource release under low demand |

A peak of 1.5 × Y places the system clearly beyond the baseline knee, so that the 25% gain is observable with margin over run-to-run variance. Five minutes of hold allow a scaling script with a one-minute observation window (QS-ELAST-01) and a three-minute window (QS-ELAST-02) to act and stabilize. A low phase of 0.2 × Y represents the normal, non-peak demand that the statement implies by calling peaks rare.

**Normal load**, used by the availability scenarios, is a constant rate of 0.5 × Y. This rate keeps the system below saturation, so that the observed errors are attributable to the induced failure or update and not to overload.

### 1.4 Hot Paths

| Path | Kind | Monolith evidence |
|---|---|---|
| `GET /api/books/{isbn}` | read by key | `monolith/src/main/java/pt/psoft/g1/psoftg1/bookmanagement/api/BookController.java:102` |
| `GET /api/books?title=` | read by query | `BookController.java:212`, `findBooks` with the `title` parameter |
| `POST /api/lendings` | write | `monolith/src/main/java/pt/psoft/g1/psoftg1/lendingmanagement/api/LendingController.java:56` |

The two book reads are the most frequent operations of a library catalogue and are served by the supplied lms-books service (`services/lms-books/src/main/java/pt/psoft/g1/psoftg1/bookmanagement/api/BookController.java:36`), so that both architectures expose them. The lending creation is included because it is the only write operation that crosses the Book, Reader and Lending modules, and therefore the path most affected by decomposition.

### 1.5 Decomposition Hypothesis

The initial decomposition, which issue #35 may revise during the ADD iterations, contains four services. The ADD iterations and the final architecture are in `docs/arqsoft/add.md`.

| Service | Origin | Responsibility |
|---|---|---|
| lms-books | supplied | Books, authors, genres |
| lms-authnusers | supplied | Users, authentication |
| lms-readers | extracted from the monolith | Reader details, genre interests |
| lms-lendings | extracted from the monolith | Lendings, lending policies |

Notifications remain in the monolith as the part not yet migrated, following the Strangler Fig approach: the statement requires progressive migration, and full feature replication is not required (rubric assessment notes).

The split follows the coupling observed in the monolith code. `Reader` extends `User` (`monolith/src/main/java/pt/psoft/g1/psoftg1/usermanagement/model/Reader.java:6`), which ties readers to the user module. `ReaderDetails` holds a many-to-many list of `Genre` interests (`monolith/src/main/java/pt/psoft/g1/psoftg1/readermanagement/model/ReaderDetails.java:45`), which ties readers to the book catalogue. `Lending` holds many-to-one references to `Book` and `ReaderDetails` (`monolith/src/main/java/pt/psoft/g1/psoftg1/lendingmanagement/model/Lending.java:68-75`). Each of these object references becomes an identifier reference across a service boundary.

The monolith has no book-copy concept: no class under `monolith/src/main/java` models a copy, and `Lending` references `Book` directly. The lost-copy user story (#43) therefore requires a new concept, which the decomposition must place.

### 1.6 Student Assignment

| Student | Issues | User story |
|---|---|---|
| diogo (Student A) | #41 | Consolidate a redundant genre into another existing genre |
| diogo (Student B) | #42 | Close a reader's membership and disable the user account |
| diogo (Student C) | #43 | Report the loss of a book copy tied to an active loan |

The statement (ARQSOFT Project 2, §1.3.2) assigns one user story to each of three students: Student A consolidates a redundant genre, Student B closes a reader's membership and Student C reports the loss of a book copy tied to an active loan. The project has one author, diogo, who implements the three stories A, B and C.

## 2. Quality Scenarios

Each scenario follows the template of the course material. The field "Rationale" states why the author chose the response measure.

### 2.1 Performance (ASR-PERF)

| Field | QS-PERF-01 |
|---|---|
| ID / ASR | QS-PERF-01 → ASR-PERF |
| Source | k6 load generator emulating anonymous and authenticated catalogue clients |
| Stimulus | Peak profile (§1.3) on `GET /api/books/{isbn}` and `GET /api/books?title=` |
| Artifact | API gateway, lms-books instances and their database |
| Environment | Peak; staging-equivalent host; N instances per service as defined in the ADRs |
| Response | Requests are served without saturation |
| Response measure | During the 1.5 × Y hold: p95 ≤ 500 ms and error rate ≤ 1%. Throughput at the p95 limit ≥ 1.25 × the throughput of the baseline at its p95 limit |
| Rationale | The 1.25 factor is the 25% gain of the statement. The same p95 and error limits as the definition of Y make the comparison consistent with the baseline knee |
| Assumptions | Same host, data set, profile and k6 version as the baseline run; three runs, median reported with minimum and maximum |
| Result (iteration 7) | Hold at 1.5 × Y met after the verified-password cache of lms-authnusers (ADR 0011): p95 12.1 ms, errors 0.02 %, median of 3 runs (`docs/arqsoft/improvements/verification.md` §13.3). The result assumes repeated logins of the same users |

| Field | QS-PERF-02 |
|---|---|
| ID / ASR | QS-PERF-02 → ASR-PERF |
| Source | k6 load generator emulating catalogue clients and librarians |
| Stimulus | Peak profile on the two read paths, combined with `POST /api/lendings` |
| Artifact | API gateway, lms-books, lms-readers, lms-lendings and their databases |
| Environment | Peak; staging-equivalent host |
| Response | Writes complete and do not starve reads |
| Response measure | Same limits as QS-PERF-01; p95 of the read paths with the write path active ≤ 1.25 × their p95 without it |
| Rationale | A 25% degradation bound mirrors the 25% gain target and tests whether write isolation (for example, separate read models) protects the read paths |
| Assumptions | Write share of the mix is fixed by the #48 profile; data set reset between runs |

### 2.2 Availability (ASR-AVAIL)

| Field | QS-AVAIL-01 |
|---|---|
| ID / ASR | QS-AVAIL-01 → ASR-AVAIL |
| Source | Fault injection script |
| Stimulus | One instance of one service stops (container killed) |
| Artifact | The affected service; the gateway or load balancer in front of it |
| Environment | Normal load (0.5 × Y); at least two instances of the affected service |
| Response | Traffic moves to the surviving instances; the orchestrator replaces the stopped instance |
| Response measure | Error rate ≤ 1% over the experiment; no interval longer than 5 s without a successful response; the configured instance count is running and healthy again within 60 s |
| Rationale | 5 s bounds the time a client perceives an outage and exceeds typical health-check intervals; 60 s covers container start time of a Spring Boot service with margin |
| Assumptions | Failure scope is one instance; duration is until automatic replacement |

| Field | QS-AVAIL-02 |
|---|---|
| ID / ASR | QS-AVAIL-02 → ASR-AVAIL |
| Source | Deployment pipeline |
| Stimulus | Rolling update of one service to a new image version |
| Artifact | The updated service |
| Environment | Normal load; at least two instances |
| Response | Instances are replaced one at a time; requests continue to be served |
| Response measure | Same limits as QS-AVAIL-01 |
| Rationale | An update is a planned instance loss; the same limits apply |
| Assumptions | The new version is backward compatible (QS-COMPAT-02) |

| Field | QS-AVAIL-03 |
|---|---|
| ID / ASR | QS-AVAIL-03 → ASR-AVAIL |
| Source | Fault injection script |
| Stimulus | All instances of one downstream service become unavailable for a bounded period |
| Artifact | The services that depend on it, the message broker, the saga participants |
| Environment | Normal load; degraded |
| Response | Requests that do not need the unavailable service continue; saga steps addressed to it remain pending in the broker or outbox |
| Response measure | Error rate of unrelated endpoints ≤ 1%; after recovery, every pending saga step completes without manual intervention and with no lost or duplicated business effect |
| Rationale | Measures failure propagation, the main availability risk introduced by distribution |
| Assumptions | Outage duration is fixed by the #46 protocol; the broker stays available |

### 2.3 Elasticity (ASR-ELAST)

| Field | QS-ELAST-01 |
|---|---|
| ID / ASR | QS-ELAST-01 → ASR-ELAST |
| Source | k6 load generator |
| Stimulus | Rise phase of the peak profile |
| Artifact | Scaling script; the scaled service |
| Environment | Rising demand |
| Response | The script adds instances |
| Response measure | The script scales up when p95 > 500 ms for 1 min |
| Rationale | The trigger equals the saturation limit of Y; a one-minute window filters short bursts |
| Assumptions | Upper instance bound fixed by host resources and recorded with the results |

| Field | QS-ELAST-02 |
|---|---|
| ID / ASR | QS-ELAST-02 → ASR-ELAST |
| Source | k6 load generator |
| Stimulus | Fall phase of the peak profile |
| Artifact | Scaling script; the scaled service; the host |
| Environment | Falling demand |
| Response | The script removes instances and the host releases resources |
| Response measure | The script scales down after 3 min below 0.5 × Y, never below 2 instances; host CPU and memory use decrease measurably after scale-down |
| Rationale | A longer window than scale-up avoids oscillation; two instances keep QS-AVAIL-01 satisfiable; resource release is the evidence of parsimonious hardware use |
| Assumptions | Resource use measured with `docker stats` or equivalent at fixed intervals |

### 2.4 Compatibility (ASR-COMPAT)

| Field | QS-COMPAT-01 |
|---|---|
| ID / ASR | QS-COMPAT-01 → ASR-COMPAT |
| Source | Developer of a provider service |
| Stimulus | A change that breaks a consumer contract, over HTTP or messaging |
| Artifact | Provider service; CI pipeline |
| Environment | Build time |
| Response | Provider verification fails |
| Response measure | The CI pipeline fails before the image is published |
| Rationale | A broken contract detected after publication can reach a client; the gate must act before |
| Assumptions | Contracts are generated by consumers and verified by providers |

| Field | QS-COMPAT-02 |
|---|---|
| ID / ASR | QS-COMPAT-02 → ASR-COMPAT |
| Source | Developer of a provider service |
| Stimulus | An additive change: a new optional field or a new endpoint |
| Artifact | Provider service; consumers |
| Environment | Build time and runtime |
| Response | Existing consumers continue without change |
| Response measure | All existing contracts pass; existing clients receive successful responses |
| Rationale | Additive change is the normal mode of independent evolution |
| Assumptions | Consumers ignore unknown fields |

| Field | QS-COMPAT-03 |
|---|---|
| ID / ASR | QS-COMPAT-03 → ASR-COMPAT |
| Source | Developer of a provider service |
| Stimulus | A field is removed or renamed |
| Artifact | Provider service API |
| Environment | Build time and runtime |
| Response | The change appears only in a new API version |
| Response measure | The change exists only under `/api/v2/...`; every `/api/v1` contract still passes |
| Rationale | The statement allows client impact only in extreme cases; a new version isolates them |
| Assumptions | The current unversioned paths (for example `/api/books`) are treated as version 1 |

### 2.5 API-Led Connectivity (ASR-API-LED)

| Field | C-API-LED |
|---|---|
| ID / ASR | C-API-LED → ASR-API-LED |
| Kind | Constraint (company SOA strategy) |
| Requirement | Experience, process and system API layers are identifiable in the design |
| Verification | Each service and endpoint in the C4 views (#37, `docs/arqsoft/views/`) is labelled with one layer; the multi-service user stories (#41–#43) enter through a process API |
| Rationale | A constraint has no response measure; it is verified by inspection of the design and code |

## 3. Driver Prioritization

| Rank | Driver | Business importance | Architectural impact | Justification |
|---|---|---|---|---|
| 1 | ASR-AVAIL | High | High | Availability is the first goal of the statement and drives redundancy, failure isolation and asynchronous coordination across the whole decomposition. |
| 2 | ASR-PERF | High | High | The 25% gain under high demand is the only quantified goal of the statement and requires both decomposition and multiple instances. |
| 3 | ASR-COMPAT | High | Medium | Unaffected clients are a business requirement, but the tactics (versioning, contracts) are local to each interface. |
| 4 | ASR-ELAST | Medium | Medium | Peaks are rare, so resource economy matters less than serving the peak; it builds on the instance model introduced for availability and performance. |
| 5 | C-API-LED | Medium | Medium | As a constraint it shapes the layering but does not compete with the quality attributes; it is satisfied by design. |

The ADD iterations (#35) address the drivers in this order. Availability and performance come first because they determine the service boundaries and the deployment model on which the other drivers depend.

## 4. Conflicts Between Drivers

**Performance against parsimonious hardware.** More instances raise throughput (QS-PERF-01) but consume CPU and memory that the statement asks to use parsimoniously. On a single host, extra instances also compete for the same cores, so the gain may flatten or reverse. The author resolves the conflict through elasticity: instances are added only above the latency limit and removed after the fall (QS-ELAST-01, QS-ELAST-02). The infrastructure overhead of the microservice architecture (gateway, broker, several databases) is reported against the baseline and not hidden.

**Elasticity and availability against consistency.** Independent scaling and failure isolation (QS-AVAIL-03) require each service to own its data and to coordinate the multi-service user stories through sagas and domain events. The result is eventual consistency: for a bounded time, for example, a genre may be consolidated in lms-books while lms-readers still lists the old genre as an interest. The invariants that the statement attaches to the user stories of §1.6 must hold after the saga completes, and compensations must restore them when a step fails. The author accepts this window in exchange for availability and records its bound in the experiments.

**Performance against availability.** A floor of two instances (QS-ELAST-02) costs resources during low demand but keeps QS-AVAIL-01 satisfiable. Health checks and retries also add latency and load.

**Compatibility against independent evolution.** Contract tests and API versioning (QS-COMPAT-01 to QS-COMPAT-03) protect clients but slow provider change: every breaking change requires a new version and a period in which both versions run. The author limits the cost by allowing additive change without a new version (QS-COMPAT-02).

**API-led layering against performance.** Each additional layer adds a network hop to the request path. The layering is therefore applied where it composes several services (process APIs for the user stories) and not on single-service read paths, which keeps the hot paths of QS-PERF-01 short.

## 5. Calibration and Traceability

Every value expressed in terms of Y becomes concrete after the first baseline run (#34, #45). The calibrated Y, the commit SHA of the baseline tag and the path of the raw k6 results are then recorded in the results of #45. Issue #47 verifies that every identifier in this document is cited by at least one ADR, view, test and result.

### 5.1 Origin of the Scenarios and Targets (Accepted Loss)

The statement asks for quality scenarios "elicited and refined by the students through questions to the Product Owner (PO)" (ARQSOFT Project 2, §1.3.1). No elicitation session took place. Every scenario and every target in this document was defined by the author from the statement, the stack configuration and common practice; none is an agreed stakeholder requirement. This gap is accepted as a loss, as in `docs/odsoft/protocol/README.md` §12. The table records the reason for each value, so that each value can be revised when a stakeholder target becomes available.

| Value | Used in | Reason |
|---|---|---|
| 1.25 × baseline throughput | QS-PERF-01 | The 25% gain is stated by the statement; it is the only target not chosen by the author |
| p95 ≤ 500 ms | Y (§1.2), QS-PERF-01, QS-ELAST-01 | Common upper bound for interactive requests; the same value as the ODSOFT protocol, so that "high demand" has one meaning in both courses |
| Error rate ≤ 1% | Y (§1.2), QS-PERF-01, QS-AVAIL-01 to QS-AVAIL-03 | Separates isolated faults from a saturated service |
| Y | §1.2, §1.3, QS-ELAST-02 | Measured on the baseline, not chosen (§1.2) |
| Read p95 ≤ 1.25 × without writes | QS-PERF-02 | Mirrors the 25% gain target as a degradation bound |
| 5 s without a successful response | QS-AVAIL-01, QS-AVAIL-02 | Longest interruption that a client perceives as a retry rather than an outage |
| 60 s to recover | QS-AVAIL-01, QS-AVAIL-02 | Covers the start time of a Spring Boot service and the health-check intervals with margin |
| Scale up after 1 min above the p95 limit | QS-ELAST-01 | The trigger equals the saturation limit of Y; one minute filters short bursts |
| Scale down after 3 min below 0.5 × Y, minimum 2 instances | QS-ELAST-02 | A longer window than scale-up avoids oscillation; two instances keep QS-AVAIL-01 satisfiable |
