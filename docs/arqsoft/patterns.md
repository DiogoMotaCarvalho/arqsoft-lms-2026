# Patterns and How They Complement Each Other

This document maps the patterns required by the project to the decisions that apply them, and explains how they depend on each other and where their combined limits are. Each pattern is justified in its ADR; the design iterations are in `docs/arqsoft/add.md`; the views are in `docs/arqsoft/views/`.

## 1. Patterns and Decisions

| Pattern | ADR | Where it applies | Main driver |
|---|---|---|---|
| Strangler Fig | 0003 | `lms-gateway`, all client paths | Migration constraint, QS-COMPAT-02 |
| Database per service | 0004 | lms-books, lms-authnusers, lms-readers, lms-lendings, lms-library-process | QS-AVAIL-03 |
| Domain events, messaging via a broker | 0005 | All service-to-service traffic, `lms.events` and `lms.commands` | QS-AVAIL-03 |
| Transactional outbox, idempotent consumer | 0006 | Every publisher and consumer | QS-AVAIL-03, #41–#43 |
| Saga (orchestrated) | 0007 | `lms-library-process`; stories #41, #42, #43 | #41–#43, QS-AVAIL-03 |
| CQRS | 0008 | lms-lendings reports | QS-PERF-02 |
| Polyglot persistence | 0004, 0008 | PostgreSQL for write models, MongoDB for the lms-lendings read model | QS-PERF-02 |
| API-led connectivity | 0009 | Experience, process and system layers | C-API-LED, QS-COMPAT-* |

## 2. Complementarity

```
Strangler Fig ──moves capability + data──▶ Database per service
                                              │ no joins, no shared transactions
                       ┌──────────────────────┼───────────────────────┐
                       ▼                      ▼                       ▼
              Saga (cross-service      Domain events via        CQRS read model
              invariants)              broker (replicas)        (cross-context reports)
                       │                      │                       ▲
                       └──── reliable by ─────┴──── Outbox + idempotent consumer
                                                     feeds ───────────┘
```

- **Strangler Fig needs database per service.** A route is moved together with the data it serves (ADR 0003), otherwise the monolith and the new service would disagree.
- **Database per service creates the need for the other patterns.** It removes joins and multi-table transactions across contexts. Cross-context invariants move to sagas, cross-context validation to replicas fed by events, and cross-context reports to the CQRS read model.
- **The outbox makes saga steps and events reliable.** Without it, a crash between a commit and a publish loses a saga reply or an event, and the saga stalls or a replica diverges. Idempotent consumers make the at-least-once delivery of the outbox safe for saga participants, replicas and projections.
- **Events feed both the replicas and the read model.** The same `books.copy.*`, `readers.reader.*` and `lendings.lending.*` events update the replicas of lms-lendings and the MongoDB projection. A new consumer needs no change in the publisher.
- **Commands validated by the owner limit the effect of stale replicas.** A replica is used to accept common requests quickly; the owner of the data has the last word in a saga step and rejects a conflicting command.
- **API-led layers give each pattern a place.** The experience layer hosts the Strangler routing; the process layer hosts the saga orchestrator; the system layer hosts the data owners, the outbox and the read model.

## 3. Combined Limits and Trade-offs

| Limit | Cause | Consequence | Reference |
|---|---|---|---|
| Replica staleness in lms-lendings | Events arrive after the outbox polling interval and broker delivery | A lending can be accepted on a copy or for a reader whose status has just changed; the owner rejects the next conflicting command and the saga compensates | add.md §10, R2 |
| Read model staleness | Same event path as the replicas | Reports lag behind the write model; measured by #40 | ADR 0008; add.md §10, R4 |
| Saga latency against one local transaction | Each step adds a database transaction, outbox polling and broker delivery | The monolith completes the same change in one transaction; the process API may answer 202 instead of 200 | ADR 0007; add.md §10, R3 |
| At-least-once duplicates | Outbox poller or consumer crash between publish and acknowledge | Every consumer stores processed message ids; ordering is guaranteed only per publisher and queue | ADR 0006 |
| Single broker | One RabbitMQ instance on one host | While it is down, sagas stay pending and replicas do not change; outboxes keep the messages | ADR 0005; add.md §10, R1 |
| Single database instances | One PostgreSQL per service and one MongoDB, each with one instance | The stop of a database stops its owner only (an improvement over the monolith), but the owner has no failover | ADR 0004; add.md §10, R6 |
| Resource use on one host | More services, databases and a broker than the baseline | Part of the host capacity is spent on infrastructure; reported by #45 | add.md §10, R5 |
| Extra hop | Gateway on every request | Adds latency to the QS-PERF-01 hot paths | ADR 0009; add.md §10, R8 |

The patterns trade immediate consistency and the simplicity of one local transaction for failure isolation and independent scaling. This trade is accepted because the highest-ranked drivers are availability and performance (`docs/arqsoft/quality-scenarios.md` §3), and because every story that crosses contexts has an owner that validates each step. The measured effect of the trade is evaluated in add.md §7 when #45, #46 and #40 provide the results.
