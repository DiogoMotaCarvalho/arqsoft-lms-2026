# Traceability Matrix and Consistency Check (issue #47)

This document links every quality scenario and every multi-service user story of ARQSOFT Project 2 to its decisions, design, views, implementation, tests and evidence, in both directions. It also lists the artifacts without a driver and the divergences between the views, the documents and the code.

## 1. Conventions

| Item | Rule |
|---|---|
| Code commit | Every repository path in this document exists at commit `f22e43e` (local `main` with #33–#46 merged). Documents and evidence that #47 adds or edits exist at the commit that adds this file. |
| Verification | `python3 docs/arqsoft/raw/check_traceability.py f22e43e` checks every cited path at that commit (see §7). |
| Groups | The matrix cites implementation (I-…) and test (T-…) groups; §3 lists their full paths. |
| Pending evidence | A cell `pending: <path>` names the exact directory or file that the run script writes. `<YYYY-MM-DD>` and `<short-sha>` are filled by the script (UTC date and the short commit of the deployed code, except where §6 states otherwise). After a run, the cell is replaced by the concrete path. |
| Design | `add.md` section of the ADD iteration that instantiates the element. |
| View | PNG in `docs/arqsoft/views/` (issue #37). |

## 2. Forward Matrix

### 2.1 Quality Scenarios

| Scenario | ADR | Design (add.md) | View | Implementation | Tests | Evidence |
|---|---|---|---|---|---|---|
| QS-PERF-01 | 0004, 0009, 0003, 0011 | §2.3, §6.1–6.2 | `c4-l2-containers.png`, `deployment-lms-arq.png` | I-STACK, I-GW, I-BOOKS-API | T-LOAD (k6 workload, not a unit test) | `performance/results/arq-compare-arq-x2/2026-12-30-d4e4fb2/summary.md` (hold table, row `all`); `performance/results/arq-compare-arq-x2-knee/2026-12-30-f4a5030/summary.md` against `performance/results/arq-compare-mono-x1-knee/2026-12-30-6a3b13c/summary.md` (monolith SHA = `p2-arqsoft-baseline`); report in `performance.md` §4. Iteration 7: `performance/results/arq-compare-arq-x2-improved/2026-12-31-109e675/summary.md` (errors 0.15 %, p95 12,435 ms; not met); cycle 2 (ADR 0011): `performance/results/arq-compare-arq-x2-improved/2027-01-01-99223ea/summary.md` (p95 12.1 ms, errors 0.02 %; met; `docs/arqsoft/improvements/verification.md` §13.3) |
| QS-PERF-02 | 0008, 0004 | §3.2, §5 | `c4-l3-lms-lendings.png` | I-REPLICA, I-READMODEL | T-REPLICA, T-READMODEL, T-LOAD | `performance/results/arq-compare-arq-x2/2026-12-30-d4e4fb2/summary.md` against `performance/results/arq-compare-arq-x2-reads/2026-12-31-7bef742/summary.md`. Iteration 7 (book-read cache, I-BOOKS-API): `performance/results/arq-compare-arq-x2-improved/2026-12-31-109e675/summary.md` against `performance/results/arq-compare-arq-x2-reads-improved/2026-12-31-109e675/summary.md` (ratio 2.6 ×; not met) |
| QS-AVAIL-01 | 0004, 0009 (two instances); 0003 | §6.1–6.3 | `deployment-lms-arq.png` | I-STACK (`replicas`, health checks, restart) | T-AVAIL | `performance/results/arq-avail-kill-lendings/2026-12-31-1b3651e/run-1/summary.md` (also `run-2`, `run-3`); met (`availability-elasticity.md` §2) |
| QS-AVAIL-02 | 0010; add.md §6.1 rolling update, §11 D7.1 | §6.1, §11 | `deployment-lms-arq.png` | I-STACK (`update_config`, `failure_action: rollback`) | `performance/resilience/arq-rolling/rolling-update.sh` | `performance/results/arq-rolling-update-improved/2026-12-31-109e675/run-{1,2,3}/summary.md` (met: errors ≤ 0.01 %, longest gap 0.060 s); `docs/arqsoft/improvements/verification.md` §7. Gap G1 closed |
| QS-AVAIL-03 | 0005, 0006, 0007, 0004 | §3, §4 | `flow-events.png`, `flow-commands.png`, `c4-l2-containers.png` | I-KIT, I-REPLICA, I-SAGA | T-KIT, T-REPLICA, T-SAGA | `performance/results/arq-avail-stop-books/2026-12-31-3decdbf/run-1/summary.md` (also `run-2`, `run-3`) (with `convergence/convergence.log`); met (`availability-elasticity.md` §3); `docs/arqsoft/raw/39-messaging/2026-12-30-7f75b3c/convergence.log`; baseline contrast: `performance/results/arq-baseline-db-stop/2026-12-31-6a3b13c/x1/summary.md` |
| QS-ELAST-01 | 0010; add.md §6.1 script-driven scaling | §6.1, §11 | `deployment-lms-arq.png` | I-SCALE | T-SCALE | `performance/results/arq-elasticity/2026-12-31-f43cc68/run-1/scale.log` (also `run-2`, `run-3`), `replicas.csv`, `summary.md`; met (`availability-elasticity.md` §4). Iteration 7: `performance/results/arq-elasticity-improved/2026-12-31-109e675/` (rules met, no capacity gain; `docs/arqsoft/improvements/verification.md` §6) |
| QS-ELAST-02 | none specific; add.md §6.1 | §6.1 | `deployment-lms-arq.png` | I-SCALE | T-SCALE | `performance/results/arq-elasticity/2026-12-31-f43cc68/run-1/scale.log` (also `run-2`, `run-3`), `replicas.csv`, `stats.csv`; met (`availability-elasticity.md` §4) |
| QS-COMPAT-01 | 0005, 0009 | §4.4 | `flow-events.png`, `flow-commands.png` | I-PACT | T-PACT | `docs/arqsoft/raw/44-contracts/2026-12-29-a9fa160-contract-break/` with `docs/arqsoft/demo/arq-contract-break.patch` (verification and `can-i-deploy` fail). CI gate `arqsoft-ci` (`infra/ci/arqsoft/Jenkinsfile`): pass `docs/arqsoft/raw/44-contracts/2027-01-01-b9784b2-u7-pass/`, block `docs/arqsoft/raw/44-contracts/2027-01-01-138b9f2-u7-block/`. Gap G2 closed (§5) |
| QS-COMPAT-02 | 0003, 0009, 0004 | §3.4 | `c4-l2-containers.png` | I-PACT, I-GW | T-PACT, T-GW | `docs/arqsoft/raw/44-contracts/2026-12-29-0b43922/`, `docs/arqsoft/raw/44-contracts/2026-12-29-1f1d15d/`, `docs/arqsoft/raw/44-contracts/2026-12-30-a97da31/`; additive case `docs/arqsoft/demo/arq-contract-additive.patch` (local run only, `contracts.md` §6) |
| QS-COMPAT-03 | 0009, 0003 | §2.3 | none | I-GW, I-PACT | T-GW, T-PACT | `GET /api/v2/books/{isbn}` (`BookV2Controller`) renames `genre` to `genreName`; `GET /api/books/{isbn}` keeps `genre`. Evidence: `BookV2ControllerTest`, the v1 and v2 interactions of `lms-gateway-lms-books.json` (`BooksApiContractTest`, verified by `BooksContractTest`), the v2 row of `LegacyPathRoutingTest`. Gap G3 closed (§5) |
| C-API-LED | 0009, 0007, 0003 | §2.3–2.4 | `c4-l1-context.png`, `c4-l2-containers.png`, `c4-l3-lms-library-process.png` | I-GW, I-SAGA | T-GW, T-SAGA | `docs/arqsoft/raw/38-lms-arq/2026-12-29-77c4a03/`, `docs/arqsoft/raw/38-lms-arq/2026-12-29-b5e3fd2/`, `docs/arqsoft/raw/38-lms-arq/2026-12-30-7f75b3c/` (smoke through the gateway); inspection of the views |

### 2.2 User Stories

| Story | ADR | Design (add.md) | View | Implementation | Tests | Evidence |
|---|---|---|---|---|---|---|
| #41 genre consolidation | 0007, 0005, 0006 | §4.2 | `seq-41-genre-consolidation.png`, `flow-commands.png` | I-SAGA, I-41 | T-SAGA, T-41, T-PACT | `docs/arqsoft/raw/stories/41/2026-12-30-7f75b3c/genre-consolidation.log` |
| #42 membership closure | 0007, 0005, 0006 | §4.2 | `seq-42-membership-closure.png`, `flow-commands.png` | I-SAGA, I-42 | T-SAGA, T-42, T-PACT | `docs/arqsoft/raw/stories/42/2026-12-30-7f75b3c/membership-closure.log` |
| #43 lost book copy | 0007, 0005, 0006, 0004 (`BookCopy`) | §3.2, §4.2 | `seq-43-lost-copy.png`, `flow-commands.png` | I-SAGA, I-43 | T-SAGA, T-43, T-PACT | `docs/arqsoft/raw/stories/43/2026-12-30-7f75b3c/lost-copy.log` |
| Reports (CQRS, #40) | 0008 | §5 | `c4-l3-lms-lendings.png` | I-READMODEL | T-READMODEL | `performance/results/arq-cqrs-staleness/2026-12-30T0639Z-7f75b3c/summary.json` |

### 2.3 ADR Coverage

| ADR | Scenarios and stories | Document |
|---|---|---|
| 0003 Strangler Fig | QS-PERF-01, QS-AVAIL-01, QS-COMPAT-02, QS-COMPAT-03, C-API-LED | `decomposition.md` §3 |
| 0004 Bounded contexts, database per service | QS-PERF-01, QS-PERF-02, QS-AVAIL-01, QS-AVAIL-03, QS-COMPAT-02, #43 | `decomposition.md` |
| 0005 RabbitMQ, events and commands | QS-AVAIL-03, QS-COMPAT-01, #41–#43 | `messaging.md` |
| 0006 Outbox, idempotent consumers | QS-AVAIL-03, #41–#43 | `messaging.md` §3–4 |
| 0007 Orchestrated sagas | QS-AVAIL-03, C-API-LED, #41–#43 | `saga-41-genre-consolidation.md`, `saga-42-membership-closure.md`, `saga-43-lost-copy.md` |
| 0008 CQRS read model | QS-PERF-02, reports | `cqrs-read-model.md` |
| 0009 API-led connectivity | QS-PERF-01, QS-AVAIL-01, QS-COMPAT-01..03, C-API-LED | `decomposition.md` §1, §3 |

ADR 0001 and ADR 0002 (single host, stand-in host) are shared with ODSOFT and constrain every experiment; they do not address one scenario.

## 3. Implementation and Test Groups

All paths at `f22e43e`.

| Group | Paths |
|---|---|
| I-STACK | `infra/stack/arqsoft.yml`, `services/lms-gateway/scripts/arq-stack.sh` |
| I-GW | `services/lms-gateway/src/main/resources/application.yml` |
| I-BOOKS-API | `services/lms-books/src/main/java/pt/psoft/g1/psoftg1/bookmanagement/api/BookController.java` |
| I-KIT | `shared/messaging` of each service, for example `services/lms-lendings/src/main/java/pt/psoft/g1/psoftg1/shared/messaging/Outbox.java`, `services/lms-lendings/src/main/java/pt/psoft/g1/psoftg1/shared/messaging/OutboxPoller.java`, `services/lms-lendings/src/main/java/pt/psoft/g1/psoftg1/shared/messaging/OutboxRelay.java`, `services/lms-lendings/src/main/java/pt/psoft/g1/psoftg1/shared/messaging/IdempotentConsumer.java`, `services/lms-lendings/src/main/java/pt/psoft/g1/psoftg1/shared/messaging/MessagingConfig.java` (same classes in lms-books, lms-readers, lms-authnusers, lms-library-process) |
| I-REPLICA | `services/lms-lendings/src/main/java/pt/psoft/g1/psoftg1/lendingmanagement/model/replica/CopyReplica.java`, `services/lms-lendings/src/main/java/pt/psoft/g1/psoftg1/lendingmanagement/model/replica/ReaderReplica.java`, `services/lms-lendings/src/main/java/pt/psoft/g1/psoftg1/lendingmanagement/infrastructure/messaging/ReplicaUpdater.java`, `services/lms-books/src/main/java/pt/psoft/g1/psoftg1/bookmanagement/model/BookCopy.java` |
| I-READMODEL | `services/lms-lendings/src/main/java/pt/psoft/g1/psoftg1/reportmanagement/services/ReportProjection.java`, `services/lms-lendings/src/main/java/pt/psoft/g1/psoftg1/reportmanagement/api/ReportController.java`, `services/lms-lendings/src/main/java/pt/psoft/g1/psoftg1/reportmanagement/services/ReadModelRebuilder.java` |
| I-SAGA | `services/lms-library-process/src/main/java/pt/psoft/g1/psoftg1/sagamanagement/services/SagaReplyDispatcher.java`, `services/lms-library-process/src/main/java/pt/psoft/g1/psoftg1/sagamanagement/services/SagaOutcomeAwaiter.java`, `services/lms-library-process/src/main/java/pt/psoft/g1/psoftg1/sagamanagement/api/OperationController.java` |
| I-41 | `services/lms-library-process/src/main/java/pt/psoft/g1/psoftg1/genreconsolidation/services/GenreConsolidationSaga.java`, `services/lms-library-process/src/main/java/pt/psoft/g1/psoftg1/genreconsolidation/api/GenreConsolidationController.java`, `services/lms-books/src/main/java/pt/psoft/g1/psoftg1/genremanagement/services/GenreConsolidationServiceImpl.java`, `services/lms-readers/src/main/java/pt/psoft/g1/psoftg1/readermanagement/services/GenreInterestServiceImpl.java` |
| I-42 | `services/lms-library-process/src/main/java/pt/psoft/g1/psoftg1/membershipclosure/services/MembershipClosureSaga.java`, `services/lms-library-process/src/main/java/pt/psoft/g1/psoftg1/membershipclosure/api/MembershipClosureController.java`, `services/lms-lendings/src/main/java/pt/psoft/g1/psoftg1/lendingmanagement/services/LendingSuspensionServiceImpl.java`, `services/lms-readers/src/main/java/pt/psoft/g1/psoftg1/readermanagement/services/MembershipServiceImpl.java`, `services/lms-authnusers/src/main/java/pt/psoft/g1/psoftg1/usermanagement/services/AccountDisablingService.java` |
| I-43 | `services/lms-library-process/src/main/java/pt/psoft/g1/psoftg1/lostcopy/services/LostCopySaga.java`, `services/lms-library-process/src/main/java/pt/psoft/g1/psoftg1/lostcopy/api/LostCopyController.java`, `services/lms-lendings/src/main/java/pt/psoft/g1/psoftg1/lendingmanagement/services/LostLendingServiceImpl.java`, `services/lms-books/src/main/java/pt/psoft/g1/psoftg1/bookmanagement/services/CopyLossServiceImpl.java`, `services/lms-readers/src/main/java/pt/psoft/g1/psoftg1/readermanagement/services/ReaderBlockServiceImpl.java` |
| I-PACT | `infra/contracts/arq-pacts.sh`, pact files in `services/lms-books/src/test/resources/pacts`, `services/lms-lendings/src/test/resources/pacts`, `services/lms-readers/src/test/resources/pacts`, `services/lms-authnusers/src/test/resources/pacts`, `services/lms-library-process/src/test/resources/pacts` |
| I-SCALE | `infra/ci/scale.sh`, `performance/resilience/arq-avail/elasticity.sh` |
| T-GW | `services/lms-gateway/src/test/java/pt/psoft/g1/psoftg1/routing/LegacyPathRoutingTest.java`, `services/lms-gateway/scripts/smoke.sh` |
| T-KIT | `services/lms-lendings/src/test/java/pt/psoft/g1/psoftg1/messaging/MessagingIntegrationTest.java`, `services/lms-books/src/test/java/pt/psoft/g1/psoftg1/messaging/MessagingIntegrationTest.java`, `services/lms-readers/src/test/java/pt/psoft/g1/psoftg1/messaging/MessagingIntegrationTest.java`, `services/lms-authnusers/src/test/java/pt/psoft/g1/psoftg1/messaging/MessagingIntegrationTest.java`, `services/lms-readers/src/test/java/pt/psoft/g1/psoftg1/shared/messaging/OutboxTest.java`, `services/lms-readers/src/test/java/pt/psoft/g1/psoftg1/shared/messaging/IdempotentConsumerTest.java`, `monolith/src/test/java/pt/psoft/g1/psoftg1/notificationmanagement/infrastructure/messaging/LendingEventsConsumerIT.java` |
| T-REPLICA | `services/lms-lendings/src/test/java/pt/psoft/g1/psoftg1/lendingmanagement/infrastructure/messaging/ReplicaUpdaterTest.java`, `services/lms-lendings/src/test/java/pt/psoft/g1/psoftg1/lendingmanagement/services/LendingServiceImplTest.java` |
| T-READMODEL | `services/lms-lendings/src/test/java/pt/psoft/g1/psoftg1/reportmanagement/services/ReportProjectionTest.java`, `services/lms-lendings/src/test/java/pt/psoft/g1/psoftg1/reportmanagement/ReadModelIntegrationTest.java`, `services/lms-gateway/scripts/cqrs-staleness.py` |
| T-SAGA | `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/sagamanagement/services/SagaOutcomeAwaiterTest.java`, `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/sagamanagement/api/OperationResponsesTest.java` |
| T-41 | `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/genreconsolidation/services/GenreConsolidationSagaTest.java`, `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/messaging/GenreConsolidationSagaIntegrationTest.java`, `services/lms-books/src/test/java/pt/psoft/g1/psoftg1/messaging/GenreConsolidationIntegrationTest.java`, `services/lms-readers/src/test/java/pt/psoft/g1/psoftg1/messaging/GenreInterestIntegrationTest.java`, `services/lms-gateway/scripts/genre-consolidation.sh` |
| T-42 | `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/membershipclosure/services/MembershipClosureSagaTest.java`, `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/messaging/MembershipClosureSagaIntegrationTest.java`, `services/lms-lendings/src/test/java/pt/psoft/g1/psoftg1/messaging/LendingSuspensionIntegrationTest.java`, `services/lms-readers/src/test/java/pt/psoft/g1/psoftg1/messaging/MembershipIntegrationTest.java`, `services/lms-authnusers/src/test/java/pt/psoft/g1/psoftg1/messaging/AccountStatusIntegrationTest.java`, `services/lms-gateway/scripts/membership-closure.sh` |
| T-43 | `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/lostcopy/services/LostCopySagaTest.java`, `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/messaging/LostCopySagaIntegrationTest.java`, `services/lms-lendings/src/test/java/pt/psoft/g1/psoftg1/messaging/LostLendingIntegrationTest.java`, `services/lms-books/src/test/java/pt/psoft/g1/psoftg1/messaging/CopyLossIntegrationTest.java`, `services/lms-readers/src/test/java/pt/psoft/g1/psoftg1/messaging/ReaderBlockIntegrationTest.java`, `services/lms-gateway/scripts/lost-copy.sh` |
| T-PACT | `services/lms-books/src/test/java/pt/psoft/g1/psoftg1/contracts/BooksContractTest.java`, `services/lms-lendings/src/test/java/pt/psoft/g1/psoftg1/contracts/CopyEventsContractTest.java`, `services/lms-gateway/src/test/java/pt/psoft/g1/psoftg1/contracts/BooksApiContractTest.java`, `services/lms-gateway/src/test/java/pt/psoft/g1/psoftg1/contracts/LibraryProcessApiContractTest.java` (31 `*ContractTest` classes in total, listed in `contracts.md` §2–3) |
| T-LOAD | `performance/load/arq-compare/run.sh`, `performance/load/arq-compare/compare.js`, `performance/load/arq-compare/compare_summary.py` |
| T-AVAIL | `performance/resilience/arq-avail/kill-instance.sh`, `performance/resilience/arq-avail/stop-books.sh`, `performance/resilience/arq-avail/gaps.py`, `performance/load/arq-avail/mix.js` |
| T-SCALE | `performance/resilience/arq-avail/elasticity.sh` |

## 4. Reverse Walk: Artifacts Without a Driver

| Artifact | Status |
|---|---|
| Lending policies and fines in lms-lendings (Standard and Adaptive policies) | Functional carry-over of Project 1 (add.md §3.2); no P2 scenario. Kept so that the migrated capability is complete. |
| `POST /api/lendings/read-model/rebuild` and `ReadModelRebuilder` | Operational support of ADR 0008 (recovery after a MongoDB loss); no scenario measures it. |
| `CreateReaderAccount` command (lms-readers → lms-authnusers) | Consequence of the reader/user split of ADR 0004; covered by T-KIT and T-PACT; no scenario of its own. |
| Reports that stay routed to the monolith (gateway order 10) | Not rebuilt by #40; driven only by the Strangler Fig constraint (ADR 0003). They read the monolith database and are stale for data of the new services (`decomposition.md` §6). |
| `docs/arqsoft/raw/module_coupling.py` | Assessment input (`assessment.md` §4.1), not a scenario. |
| `performance/load/arq-baseline/knee.sh` | Baseline reference knee on the bootstrap data set; Y itself comes from `arq-compare-mono-x1-knee` (`assessment.md` §6.2). |

No other ARQSOFT code or test path was found without a scenario, story or ADR.

## 5. Gaps

| ID | Gap | Effect |
|---|---|---|
| G1 | Closed. QS-AVAIL-02 had no ARQSOFT experiment. `performance/resilience/arq-rolling/rolling-update.sh` now updates lms-lendings under load. | Met in 3 of 3 runs (`performance/results/arq-rolling-update-improved/2026-12-31-109e675/`; add.md §11). |
| G2 | Closed. QS-COMPAT-01 asks that the CI pipeline fails before the image is published. The Jenkins job `arqsoft-ci` runs `verify`, the contract tests, the broker verification and `can-i-deploy` for the new services. | Met: green build on `improve/p2`, build blocked in `Contract gate` by a breaking change (add.md §11, D7.4). The new services have no image publication stage yet; the gate blocks the build result. |
| G3 | Closed. QS-COMPAT-03 had no `/api/v2` path. Now `GET /api/v2/books/{isbn}` renames `genre` to `genreName`, and the v1 pact interaction of `GET /api/books/{isbn}` still passes (`contracts.md` §3, §4). | Demonstrated by a local run of the tests; no broker run yet. |
| G4 | Closed. The measured evidence of §6 exists for #34, #45 and #46. | add.md §7 records every result and verdict. |
| G5 | Closed. ADR 0010 records script-driven scaling, the rolling update and the CPU allocation with alternatives and revisit conditions. | ADR 0010. |

## 6. Pending Cells

Each row is filled mechanically when the run script writes its result. The scripts are listed in the third column.

| Issue | Expected path | Script |
|---|---|---|
| #34 | done: `performance/results/arq-baseline-knee/2026-12-31-6a3b13c/x1/run-1/steps.md` (also `x1/run-2`, `x1/run-3`, `x2/run-1` to `x2/run-3`) (knee not reached at 1,200) | `performance/load/arq-baseline/knee.sh` |
| #34 | done: `performance/results/arq-baseline-db-stop/2026-12-31-6a3b13c/x1/summary.md` | `performance/resilience/arq-baseline-db-stop/db-stop.sh` |
| #45 | done: `performance/results/arq-compare-mono-x1-knee/2026-12-30-6a3b13c/summary.md` (gives Y) | `performance/load/arq-compare/run.sh` |
| #45 | done: `performance/results/arq-compare-mono-x2-knee/2026-12-30-6a3b13c/summary.md` | idem |
| #45 | done: `performance/results/arq-compare-arq-x2-knee/2026-12-30-f4a5030/summary.md` | idem |
| #45 | done: `performance/results/arq-compare-mono-x1/2026-12-30-6a3b13c/summary.md` | idem |
| #45 | done: `performance/results/arq-compare-mono-x2/2026-12-30-6a3b13c/summary.md` | idem |
| #45 | done: `performance/results/arq-compare-arq-x2/2026-12-30-d4e4fb2/summary.md` | idem |
| #45 | done: `performance/results/arq-compare-arq-x2-reads/2026-12-31-7bef742/summary.md` | idem (`MIX=reads`) |
| #46 | done: `performance/results/arq-avail-kill-lendings/2026-12-31-1b3651e/run-1/summary.md` (also `run-2`, `run-3`) | `performance/resilience/arq-avail/kill-instance.sh` |
| #46 | done: `performance/results/arq-avail-stop-books/2026-12-31-3decdbf/run-1/summary.md` (also `run-2`, `run-3`) | `performance/resilience/arq-avail/stop-books.sh` |
| #46 | done: `performance/results/arq-elasticity/2026-12-31-f43cc68/run-1/summary.md` (also `run-2`, `run-3`), `scale.log`, `replicas.csv` (`SERVICE=lms-authnusers LOGIN_SHARE=0.25`) | `performance/resilience/arq-avail/elasticity.sh` |

## 7. Consistency Check

The check compared the identifiers, names, numbers and paths of `quality-scenarios.md`, `assessment.md`, `add.md`, `patterns.md`, the documents of #38–#46, ADR 0003–0009, the views of #37 and the code at `f22e43e`.

### 7.1 Divergences Resolved in the Documents

| # | Divergence | Resolution |
|---|---|---|
| 1 | ADR 0005 gave `books.copy.lost` and `readers.reader.blocked` as routing key examples; the code publishes `books.copy.status-changed` and `readers.reader.status-changed`. | ADR 0005 uses the implemented keys. |
| 2 | ADR 0007 and add.md §4.2 described #41 as four steps; the code has three commands (`ConsolidateGenre` marks and moves, `ReplaceGenreInterest`, `FinalizeGenreMerge`). | Both list the implemented commands. |
| 3 | ADR 0007 and add.md §4.2 deferred the compensations to the specs. | Both name `RevertGenreConsolidation`, `ReopenMembership`/`ResumeLending`, `RestoreLostCopy`/`ReopenLending`. |
| 4 | ADR 0007 named a `SUSPENDED` soft state; the code uses the flag `lending_suspended` on the reader replica. | ADR 0007 names the flag. |
| 5 | ADR 0008 said the projection consumes `readers.*` events and stores one document per report row; the code consumes lending, copy, book and genre events and stores one fact per lending. | ADR 0008 aligned with `cqrs-read-model.md`. |
| 6 | quality-scenarios C-API-LED cited the C4 views as #38; they are #37. | Corrected. |
| 7 | Three definitions of the Y used by the experiments: baseline knee (quality-scenarios §1.2), `knee.sh` on the bootstrap data (assessment §6) and the knee of `lms-arq` (availability-elasticity §1). P2-ORCHESTRATION §2 and the #45 decision fix Y on the monolith. | Y = median knee of `arq-compare-mono-x1-knee`, in iterations per second, in quality-scenarios §1.2, assessment §6.2 and availability-elasticity §1 and §6. |
| 8 | decomposition.md §3 routed the three rebuilt reports to the monolith "until #40"; the gateway routes them to lms-lendings at order 5. | Route table and §6 updated. |
| 9 | contracts.md §2 had an empty line inside the message table, which splits the table, and stated that #42 adds its pacts later. | Line removed; the #42 row points to `saga-42-membership-closure.md` §4. |
| 10 | cqrs-read-model.md gave the staleness result path as `<date>-<sha>`; the script writes `<YYYY-MM-DD>T<HHMM>Z-<short-sha>`. | Path corrected. |
| 11 | add.md §7 cited "#39 and pipeline evidence" for QS-COMPAT; the evidence is from #44. | Row updated with the #44 evidence and gaps G2, G3. |

### 7.2 Divergences in the Views (Not Edited by #47)

| View | Divergence | Correct value |
|---|---|---|
| `c4-l3-lms-lendings.png`, `c4-l2-containers.png` (README note) | Report controller path `/api/lendings/reports/*` | `/api/books/top5`, `/api/genres/lendingsPerMonthLastTwelveMonths`, `/api/genres/lendingsAverageDurationPerMonth` (`cqrs-read-model.md` §1) |
| `seq-43-lost-copy.png`, `flow-commands.png` | "revert MarkCopyLost", "MarkCopyLost (+ revert)" | `RestoreLostCopy` (`saga-43-lost-copy.md` §4) |
| `deployment-lms-arq.png` | Database service names `postgres-books`, `postgres-authnusers`, `postgres-readers`, `postgres-lendings`, `postgres-process`, `postgres-monolith`, `mongodb` | `books-db`, `users-db`, `readers-db`, `lendings-db`, `process-db`, `monolith-db`, `lendings-mongo` (`infra/stack/arqsoft.yml`) |
| `views/README.md` | States that the report path is a placeholder until #40 | #40 is merged; the note and the view need the paths above |

### 7.3 Divergences Listed, Not Resolved

| Divergence | Reason |
|---|---|
| `knee.sh` and `db-stop.sh` name result folders with the local date; every other script uses the UTC date. | Script change outside #47. Equal on a host in UTC. |
| ADR 0006 expects "a shared library or template"; the kit is copied into each service (`messaging.md` §8). | The ADR consequence describes the option; the copy is a recorded decision of #39. |
| quality-scenarios §1.2 defines Y in requests per second; #45 measures it in iterations per second (about 1.15 requests per iteration with `MIX=full`, `performance.md` §2.3). | The unit is stated in quality-scenarios §1.2; the scenario text keeps "requests" as the general term. |
| `add.md` cites code at `fb7bae6`, quality-scenarios at `8d18b0e`, ADRs at `f0a1b4d`. | Each document pins the commit it was written against; the monolith lines cited are unchanged at `f22e43e`. |

## 8. Path Check

```sh
python3 docs/arqsoft/raw/check_traceability.py f22e43e
```

The script reads this file, takes every backticked repository path (`services/`, `monolith/`, `infra/`, `performance/`, `docs/`), skips paths with a `<placeholder>`, and checks with `git cat-file -e` that the path exists at the given commit. Paths under `docs/` that #47 adds are checked against `HEAD`. Bare PNG names are checked under `docs/arqsoft/views/`.
