---
status: accepted
---

# RabbitMQ broker with domain events and commands

Author: diogo.

All service-to-service traffic goes through one RabbitMQ broker. HTTP is used only from clients to the gateway and from the gateway to the process and system APIs (ADR 0009).

- **Domain events** are published to the topic exchange `lms.events` with the routing key `<service>.<aggregate>.<event>` (for example `books.copy.status-changed`, `readers.reader.status-changed`, `lendings.lending.returned`; the full list is in `docs/arqsoft/messaging.md` §1). Consumers bind by pattern; the publisher does not know them.
- **Commands and replies** go through the direct exchange `lms.commands`. A check that needs data of another context is a command validated by the data owner. For example, lms-lendings rejects `SuspendLending` when the reader has active loans. No service reads another service's data to decide.
- Every message has the envelope `messageId`, `correlationId`, `type`, `version`, `occurredAt`, `payload`.
- A message that fails 3 times goes to a dead-letter queue.

Event publishers and consumers are listed in `docs/arqsoft/add.md` §4.3. lms-books already uses RabbitMQ (`services/lms-books/pom.xml:159`; `services/lms-books/src/main/java/pt/psoft/g1/psoftg1/configuration/RabbitmqClientConfig.java:17-18` at `f0a1b4d`), so the broker is not a new technology.

## Drivers

- QS-AVAIL-03: a stopped service must not stop the services that interact with it.
- QS-COMPAT-01, QS-COMPAT-03: message contracts are explicit and versioned, and verified with Pact message pacts.
- Functional drivers #41, #42, #43: replicas (ADR 0004) and saga steps (ADR 0007).

## Considered options

- **RabbitMQ for all service-to-service traffic (chosen).** Pros: messages wait in queues while a consumer is down; publishers do not depend on consumer availability; already in the stack; topic and direct exchanges match events and commands. Cons: eventual consistency everywhere; the broker becomes a shared dependency; debugging spans several logs, linked by `correlationId`.
- **Synchronous HTTP between services.** Pros: simple request-response; immediate consistency of reads. Cons: a chain of calls fails when any callee fails, which repeats the failure propagation of the monolith (`docs/arqsoft/assessment.md` §3) over the network; latencies add up on `POST /api/lendings` (QS-PERF-02).
- **Mixed: HTTP queries plus messaging for changes.** Pros: fresh reads without replicas. Cons: the availability of the caller still depends on the callee for every query; two integration styles to test and operate.
- **Kafka.** Pros: durable log, replay of events, high throughput. Cons: new technology for the team; no built-in per-message routing to command queues and dead-lettering in the same form; ZooKeeper or KRaft adds resource use on one host; the throughput of this system does not need it.

## Consequences

- Each service can be stopped without immediate errors in other services; work waits in its queue.
- Delivery is at least once. Publishers need the outbox (ADR 0006) and consumers must be idempotent.
- A new consumer of an event needs no change in the publisher.
- Contract tests cover messages as well as HTTP.

## Residual risks

- RabbitMQ is a single instance on one host (add.md §10, R1). While it is down, events stay in the outbox tables and sagas stay pending.
- Duplicates from at-least-once delivery, absorbed by `processed_message` (ADR 0006).
- Replicas built from events are stale for the duration of the event latency.

## Revisit when

- Event replay to rebuild a read model becomes a frequent need; this would favour a log-based broker.
- A use case needs a read that cannot be stale and the owner cannot validate the request through a command.

## Where it applies

Every interaction between lms-library-process, lms-books, lms-authnusers, lms-readers, lms-lendings and the monolith (notifications). Views: `docs/arqsoft/views/flow-events.png`, `docs/arqsoft/views/flow-commands.png`.
