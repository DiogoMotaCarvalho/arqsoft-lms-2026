---
status: accepted
---

# Orchestrated sagas in lms-library-process

Author: diogo.

The user stories that change data in more than one service run as orchestrated sagas in `lms-library-process`. The orchestrator stores the state of each saga in its own PostgreSQL database, sends one command at a time over `lms.commands` (ADR 0005) and waits for the reply. A check is a command validated by the data owner; a rejection is a normal reply. When a step is rejected, the orchestrator sends the compensating commands of the completed steps in reverse order.

| Story | Steps (owner) |
|---|---|
| #41 genre consolidation | `ConsolidateGenre`: mark the genre `MERGED` and reassign its books (lms-books) → `ReplaceGenreInterest` (lms-readers) → `FinalizeGenreMerge` (lms-books) |
| #42 membership closure | `SuspendLending` (lms-lendings) → `CloseMembership` (lms-readers) → `DisableUser` (lms-authnusers) |
| #43 lost copy | `CloseLendingAsLost` (lms-lendings) → `MarkCopyLost` (lms-books) → `BlockReader` (lms-readers) |

The compensations are `RevertGenreConsolidation` (#41), `ReopenMembership` and `ResumeLending` (#42), and `RestoreLostCopy` and `ReopenLending` (#43); they are described in `docs/arqsoft/saga-41-genre-consolidation.md`, `saga-42-membership-closure.md` and `saga-43-lost-copy.md`. The process API waits up to 5 s for the outcome and answers 200 (completed), 409 (rejected and compensated) or 202 with `Location: /api/v1/operations/{id}` (`docs/arqsoft/add.md` §4.2).

## Drivers

- Functional drivers #41, #42, #43.
- QS-AVAIL-03: a saga survives the stop of a participant and completes after recovery.
- QS-AVAIL-01: no client waits more than 5 s without an answer.

## Considered options

- **Orchestration with explicit compensation (chosen).** Pros: the order and the compensations of each story are in one place; the saga state can be queried (`/api/v1/operations/{id}`); participants do not know each other. Cons: one more service; the orchestrator must be available for a saga to progress (its state is in a database, so any instance can resume it).
- **Choreography.** Pros: no central element; fewer messages. Cons: the order and the compensations are spread across four services; no element holds the state of a story; a new step changes several services.
- **Two-phase commit.** Pros: atomic outcome; no compensation logic. Cons: not supported by RabbitMQ with the selected databases; participants hold locks while the coordinator is down, which contradicts QS-AVAIL-03.

## Consequences

- Each story is a sequence of local transactions; intermediate states are visible (for example a genre in `MERGED` state, a suspended lending).
- Saga latency is the sum of the steps, each with outbox polling and broker delivery, instead of one local transaction in the monolith.
- Each step and each compensation must be idempotent (ADR 0006).

## Residual risks

- Saga latency against one local transaction: the 5 s bound can be exceeded under load, and the client then receives 202 (add.md §10, R3).
- A compensation can itself fail; it is retried, and after 3 failures its message goes to the dead-letter queue and needs manual action.
- Other requests can observe the intermediate states (no isolation between sagas). Soft states such as a `MERGED` genre and a suspended lending (`lending_suspended` on the reader replica of lms-lendings) make this explicit.

## Revisit when

- Most sagas end with 202 under the load of #45; the waiting bound or the step count must then change.
- A story needs isolation that soft states cannot give.

## Where it applies

`lms-library-process` and the participants lms-books, lms-readers, lms-lendings, lms-authnusers. Views: `docs/arqsoft/views/c4-l3-lms-library-process.png`, `docs/arqsoft/views/seq-41-genre-consolidation.png`, `docs/arqsoft/views/seq-42-membership-closure.png`, `docs/arqsoft/views/seq-43-lost-copy.png`.
