---
status: accepted
---

# CQRS read model in MongoDB

Author: diogo.

lms-lendings separates its write side and its read side. Commands change the write model in PostgreSQL (ADR 0004). A projection component in lms-lendings consumes `lendings.lending.*`, `books.copy.*`, `books.book.*` and `books.genre.merged` events (ADR 0005, `docs/arqsoft/cqrs-read-model.md` §3) and writes denormalized documents to a MongoDB database owned by lms-lendings. The report endpoints read only from MongoDB. Three reports are built by #40, which also measures the staleness: the time from the commit of the source change to its visibility in the report. PostgreSQL for writes and MongoDB for reports make the system polyglot.

In the monolith, the reports join `lending`, `book`, `genre` and `reader_details` in one database (B8, `docs/arqsoft/assessment.md`). After the split of ADR 0004 no database contains all these tables.

## Drivers

- QS-PERF-02: read p95 with concurrent writes ≤ 1.25 × read p95 without writes.
- ASR-PERF: analytical load must not compete with the write hot path `POST /api/lendings`.

## Considered options

- **CQRS with a MongoDB read model (chosen).** Pros: one denormalized document per lending (`lending_facts`), no joins at query time; analytical reads use a separate engine and do not load the transactional store; the read model can be rebuilt from the write models. Cons: eventual consistency; one more datastore to operate on one host; the team must maintain projections.
- **Redis cache in front of the existing queries.** Pros: very fast reads; simple. Cons: the queries to fill the cache still need data from several services; cache invalidation across services is hard; a cache miss still pays the full cost.
- **SQL views on the write model.** Pros: no new technology; always consistent. Cons: book and genre data are not in the lendings database; the views run on the transactional engine and compete with writes, which is the defect of B8.
- **Read model in PostgreSQL.** Pros: one engine type. Cons: the denormalized report shape fits a document store; the same engine type gives less isolation of analytical load (`docs/arqsoft/add.md` §5.1).

## Consequences

- Report queries do not touch the write side and do not depend on the availability of lms-books or lms-readers.
- Reports are eventually consistent.
- The projection must be idempotent and must tolerate events in a different order across publishers (ADR 0006).

## Residual risks

- Report staleness (add.md §10, R4), to be measured by #40.
- MongoDB is a single instance on one host; if it stops, reports fail but lendings continue.
- One more datastore increases resource use on one host (add.md §10, R5).

## Revisit when

- #40 shows staleness above what the report users accept, or a report must be exact at query time.
- The resource overhead of MongoDB is significant in #45 compared with the gain on QS-PERF-02.

## Where it applies

lms-lendings (projection and report endpoints) and its MongoDB database. Views: `docs/arqsoft/views/c4-l3-lms-lendings.png`, `docs/arqsoft/views/flow-events.png`.
