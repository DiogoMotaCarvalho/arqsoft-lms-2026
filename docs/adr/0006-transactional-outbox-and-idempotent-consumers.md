---
status: accepted
---

# Transactional outbox and idempotent consumers

Author: diogo.

Every service that publishes messages writes them to an `outbox` table in the same database transaction as the state change. A scheduled poller in each instance reads unpublished rows, publishes them to RabbitMQ (ADR 0005) and marks them as published. Instances claim rows with `SELECT … FOR UPDATE SKIP LOCKED`, so two instances do not publish the same row concurrently (`docs/arqsoft/add.md` §6.2). Every consumer stores the `messageId` of each handled message in a `processed_message` table, in the same transaction as its own state change, and ignores a message whose id is already stored. A message that fails 3 times goes to the dead-letter queue.

The monolith shows the problem this solves. Its notification listener runs after commit and asynchronously (`monolith/src/main/java/pt/psoft/g1/psoftg1/notificationmanagement/services/LendingEventListener.java:30-31` at `f0a1b4d`). The event lives only in memory, so a crash between the commit and the listener loses it. Across processes, the same gap exists between a commit and a broker publish.

## Drivers

- QS-AVAIL-03: after a participant or the broker recovers, pending sagas complete with no lost and no duplicated effects.
- Functional drivers #41, #42, #43: every saga step must be delivered exactly once in effect.

## Considered options

- **Outbox with a scheduled poller (chosen).** Pros: atomic with the state change; only the service's own PostgreSQL and the broker are needed; simple to test. Cons: polling adds latency up to the polling interval and constant load on the database; the outbox table must be cleaned.
- **Change data capture with Debezium.** Pros: no polling; reads the write-ahead log with low latency. Cons: Kafka Connect and Debezium are new runtime elements on one host; logical replication must be enabled on every database; the team has no experience with it.
- **Publish after commit without an outbox (dual write).** Pros: no extra table; lowest latency. Cons: a crash between the commit and the publish loses the message; a publish before the commit can announce a change that is later rolled back.

## Consequences

- No state change is committed without its message, and no message is published without its committed change.
- Delivery is at least once; idempotent consumers turn it into an effect of exactly once.
- While the broker is down, messages accumulate in the outbox and are published after recovery.
- Every service has the same two tables and the same poller; a shared library or template avoids divergent implementations.

## Residual risks

- Duplicates reach consumers after a poller crash between publish and mark (accepted; absorbed by `processed_message`).
- Ordering is guaranteed only per publisher and per queue, not across services. Consumers must not depend on the order of events from different publishers.
- The polling interval adds to replica staleness and to the saga latency.

## Revisit when

- The polling interval becomes the dominant part of the saga latency or of the read model staleness measured by #40.
- Kafka is adopted (ADR 0005 revisit), which would make CDC the natural option.

## Where it applies

lms-books, lms-readers, lms-lendings, lms-authnusers and lms-library-process (publishers and consumers); the monolith as a consumer of lending events.

Views: `docs/arqsoft/views/flow-events.png` (outbox, poller, idempotent consumer, dead-letter queue).
