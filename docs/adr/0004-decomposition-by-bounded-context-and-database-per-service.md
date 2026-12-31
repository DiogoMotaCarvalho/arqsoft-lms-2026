---
status: accepted
---

# Decomposition by bounded context and database per service

Author: diogo.

The system is decomposed into one service per bounded context: lms-books (catalogue, including the new `BookCopy`), lms-authnusers (accounts and authentication), lms-readers (reader details and membership) and lms-lendings (lendings, fines, policies). The process service `lms-library-process` orchestrates the multi-service stories (ADR 0007). Notifications stay in the monolith (ADR 0003). Each service owns one PostgreSQL database; no other service reads or writes it. References across contexts are identifiers (`copyId`, `isbn`, reader number, `userId`, genre ids), not foreign keys. Where a service needs data of another context to validate a request, it keeps a local replica fed by events (ADR 0005). The context analysis and the comparison of alternatives are in `docs/arqsoft/add.md` §2.2, §3 and §8.

The monolith evidence: `Lending` holds `@ManyToOne` relations to `Book` and `ReaderDetails` (`monolith/src/main/java/pt/psoft/g1/psoftg1/lendingmanagement/model/Lending.java:68-75` at `f0a1b4d`), and `ReaderDetails` holds relations to `Reader` and `Genre` (`monolith/src/main/java/pt/psoft/g1/psoftg1/readermanagement/model/ReaderDetails.java:29,45`). These are the only relations that cross a context; the `author ↔ book` and `book ↔ genre` cycles stay inside lms-books (`docs/arqsoft/assessment.md` §4.1).

## Drivers

- QS-AVAIL-03: the stop of one database must not stop unrelated endpoints (`docs/arqsoft/assessment.md` §3.2 shows that it does in the monolith).
- QS-PERF-02 and QS-ELAST-01: lendings and catalogue scale independently.
- Functional drivers #41, #42, #43 (genre consolidation, membership closure, lost copy).
- Parsimonious use of one host (ADR 0001, ADR 0002).

## Considered options

- **One service per bounded context, database per service (chosen).** Pros: high cohesion, the internal cycles stay local; 2–3 participants per saga; failure and scaling isolation between lendings and readers; reuses the supplied services. Cons: cross-context queries need a read model (ADR 0008); four databases on one host.
- **One service per module (eight services).** Pros: finest isolation and scaling. Cons: splits the catalogue, whose cycles show it is one context; more saga participants; highest resource use on one host.
- **One circulation service for readers and lendings.** Pros: #42 and #43 become partly local transactions; fewest services. Cons: readers and lendings have different load profiles and reasons to change; a lending fault stops reader management.
- **Shared database for all services.** Pros: joins and local transactions remain possible; no replicas. Cons: keeps the single point of failure of assessment §3.2 and the schema coupling of assessment §4; a schema change of one service can break another; independent deployment is lost.

## Consequences

- Each service can change its schema and be deployed alone.
- Invariants that span contexts are enforced by the data owner through commands (ADR 0005) and by sagas (ADR 0007), not by database transactions.
- The reporting joins of the monolith (B8) cannot run; they are replaced by the CQRS read model (ADR 0008). MongoDB for that read model makes the system polyglot.
- lms-lendings holds replicas of copy availability and reader status.

## Residual risks

- Replica staleness in lms-lendings: a lending can be accepted on a copy that its owner has just marked lost. The owner rejects the conflicting command and the saga compensates (add.md §10, R2).
- Every database is a single instance on one host (add.md §10, R6).
- More containers than the baseline compete for one host (add.md §10, R5).

## Revisit when

- #45 shows that the resource overhead of four databases dominates the throughput result.
- A new story needs strong consistency between readers and lendings in most of its steps; this would favour the circulation alternative.

## Where it applies

lms-books, lms-authnusers, lms-readers, lms-lendings, lms-library-process and their databases. Views: `docs/arqsoft/views/c4-l2-containers.png`, `docs/arqsoft/views/deployment-lms-arq.png`.
