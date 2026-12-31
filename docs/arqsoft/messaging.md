# Messaging, outbox and replicas (issue #39)

This document describes how the services of `lms-arq` exchange domain events and commands through RabbitMQ (ADR 0005), how a message leaves a service in the same transaction as the business change (ADR 0006), and how the first replicas are fed. Saga logic (#41–#43), message contract tests (#44) and the read model (#40) build on it.

## 1. Topology

| Exchange | Type | Use |
|---|---|---|
| `lms.events` | topic | Domain events. Routing key `<service>.<aggregate>.<event>` |
| `lms.commands` | direct | Commands. One queue per command handler; one reply queue per orchestrator (from #41) |
| `lms.dead-letters` | direct | Dead letters. Routing key = name of the consumer queue |

Every consumer queue is durable, has the dead-letter exchange `lms.dead-letters` with its own name as dead-letter routing key, and has a durable dead-letter queue `<queue>.dlq`. Each service declares its queues and the three exchanges itself (`MessagingConfig.consumerQueue`), so no start order between services is required.

| Message | Exchange, routing key | Type | Publisher | Consumer queue |
|---|---|---|---|---|
| Copy created | `lms.events`, `books.copy.created` | `CopyCreated` | lms-books | `lendings.replicas` |
| Copy status changed | `lms.events`, `books.copy.status-changed` | `CopyStatusChanged` | lms-books | `lendings.replicas` |
| Reader registered | `lms.events`, `readers.reader.registered` | `ReaderRegistered` | lms-readers | `lendings.replicas` |
| Reader updated | `lms.events`, `readers.reader.updated` | `ReaderUpdated` | lms-readers | `lendings.replicas` |
| Reader status changed | `lms.events`, `readers.reader.status-changed` | `ReaderStatusChanged` | lms-readers (from #42, #43) | `lendings.replicas` |
| Lending created, renewed, returned, overdue | `lms.events`, `lendings.lending.{created,renewed,returned,overdue}` | `Lending{Created,Renewed,Returned,Overdue}` | lms-lendings | `books.lendings` (created, returned), `monolith.notifications` (all) |
| Create reader account | `lms.commands`, `users.account.create` | `CreateReaderAccount` | lms-readers | `authnusers.accounts` |

```mermaid
flowchart LR
  subgraph readers[lms-readers]
    RO[(outbox)]
  end
  subgraph books[lms-books]
    BO[(outbox)]
    BP[(processed_message)]
  end
  subgraph lendings[lms-lendings]
    LO[(outbox)]
    LP[(processed_message)]
  end
  subgraph users[lms-authnusers]
    UP[(processed_message)]
  end
  subgraph mono[monolith]
    MP[(processed_message)]
  end
  E{{lms.events}}
  C{{lms.commands}}
  RO -- readers.reader.* --> E
  RO -- users.account.create --> C
  BO -- books.copy.* --> E
  LO -- lendings.lending.* --> E
  E -- books.copy.*, readers.reader.* --> Q1[lendings.replicas] --> LP
  E -- lendings.lending.created, returned --> Q2[books.lendings] --> BP
  E -- lendings.lending.* --> Q3[monolith.notifications] --> MP
  C -- users.account.create --> Q4[authnusers.accounts] --> UP
```

## 2. Envelope

Every message body is a JSON envelope. The same values are copied to the AMQP properties `message_id`, `correlation_id` and `type`.

| Field | Content |
|---|---|
| `messageId` | UUID created when the message is written to the outbox |
| `correlationId` | Saga id for saga messages; the `messageId` of the causing event for a command it triggers (the `CreateReaderAccount` command carries the `messageId` of its `ReaderRegistered` event); the own `messageId` for a plain event |
| `type` | Message type, for example `CopyStatusChanged` |
| `version` | Contract version of the payload, currently `1` |
| `occurredAt` | UTC instant of the business change |
| `payload` | Message-specific JSON object |

## 3. Transactional outbox

`Outbox.publishEvent` and `Outbox.sendCommand` write a row to the table `outbox` (`message_id`, `exchange`, `routing_key`, `correlation_id`, `type`, `envelope`, `created_at`, `published_at`). Both methods use `Propagation.MANDATORY`: a call outside a transaction fails, so a message cannot be written apart from its business change. A rollback removes the row with the change.

| Publisher | Where the row is written |
|---|---|
| lms-books | `BookCopyServiceImpl.create`, `lend`, `giveBack` |
| lms-readers | `ReaderServiceImpl.create` (event and command), `update` |
| lms-lendings | `LendingEventsOutboxWriter`, a synchronous `@EventListener` of the existing `LendingEvent`; it runs inside the transaction of `LendingServiceImpl` and of the overdue sweep |

`OutboxPoller` runs with a fixed delay in every instance and calls `OutboxRelay.relayBatch` in a transaction:

1. `SELECT … WHERE published_at IS NULL ORDER BY created_at LIMIT n FOR UPDATE SKIP LOCKED` claims a batch; a second instance skips the claimed rows.
2. The batch is sent on one channel with publisher confirms (`waitForConfirmsOrDie`). Messages are persistent.
3. The rows are marked with `published_at` and the transaction commits.

When the broker is down or does not confirm, the transaction rolls back and the rows stay pending. A crash between the confirm and the commit publishes the batch again; the consumers absorb the duplicates.

## 4. Idempotent consumers and dead letters

`IdempotentConsumer.consume` reads the envelope and, in one transaction, checks the table `processed_message` (`message_id`, `type`, `processed_at`), applies the handler and stores the id. A known id is acknowledged without effect. A concurrent duplicate fails on the primary key and is retried, then ignored.

The listener containers use the Spring AMQP retry interceptor: 3 attempts, initial interval 1 s, multiplier 2, then `RejectAndDontRequeueRecoverer`, so the broker moves the message to `<queue>.dlq`. An envelope that cannot be read or a handler that fails 3 times ends in the dead-letter queue.

## 5. Replicas and account creation

| Consumer | Effect |
|---|---|
| lms-lendings `lendings.replicas` | Inserts or refreshes `COPY_REPLICA` and `READER_REPLICA`. Each event carries the `@Version` of the source aggregate; the replica stores it as `source_version` and ignores an event older than the state it holds. The local change made by `POST /api/lendings` (`AVAILABLE` → `LENT`) is later confirmed by the `CopyStatusChanged` event with a higher source version. |
| lms-books `books.lendings` | `LendingCreated` lends the copy, `LendingReturned` gives it back; a copy already in the target status is left unchanged and no event is sent. Each change is announced as `CopyStatusChanged`. |
| lms-authnusers `authnusers.accounts` | `CreateReaderAccount` creates a `READER` account with the given username, password and name, unless the username exists. A password that the account rules reject ends in the dead-letter queue. |
| monolith `monolith.notifications` | Maps each `Lending*` event to the monolith `LendingEvent` and hands the rendered notification to the existing `Notifier`. Active only when `lms.messaging.enabled=true`, which `lms-arq` sets; the monolith of `lms-mono` keeps its in-process listener and needs no broker. |

## 6. Configuration

| Property | Default | Meaning |
|---|---|---|
| `lms.messaging.enabled` | `true` (`false` in the monolith) | Starts the outbox poller and the listener containers |
| `lms.messaging.outbox.poll-delay-ms` | `500` | Fixed delay between two poller runs |
| `lms.messaging.outbox.batch-size` | `100` | Rows claimed per run |
| `lms.messaging.outbox.confirm-timeout-ms` | `5000` | Wait for the publisher confirms of a batch |
| `spring.rabbitmq.listener.simple.retry.*` | 3 attempts, 1 s, × 2 | Retry before dead-lettering |
| `management.health.rabbit.enabled` | `false` | A broker outage does not make an instance unhealthy, so Swarm does not restart instances that can still serve requests (QS-AVAIL-03) |

In `lms-arq` the host, user and password come from `SPRING_RABBITMQ_HOST`, `SPRING_RABBITMQ_USERNAME` and the existing secret `lms-arq-rabbitmq-password`; no new secret is needed.

## 7. Evidence

| Item | Location |
|---|---|
| Envelope mapping, outbox write, idempotent consumer (unit) | `MessageCodecTest`, `OutboxTest`, `IdempotentConsumerTest` in each service |
| Outbox in the transaction, rollback, refusal outside a transaction, relay with confirms, replica feeding, duplicate delivery, dead-letter queue (Testcontainers PostgreSQL and RabbitMQ) | `services/lms-lendings/src/test/java/pt/psoft/g1/psoftg1/messaging/MessagingIntegrationTest.java` |
| Copy status follows the lending events, dead-letter queue | `services/lms-books/src/test/java/pt/psoft/g1/psoftg1/messaging/MessagingIntegrationTest.java` |
| Registration publishes the reader event and the account command | `services/lms-readers/src/test/java/pt/psoft/g1/psoftg1/messaging/MessagingIntegrationTest.java` |
| Account command creates an account that can log in, dead-letter queue | `services/lms-authnusers/src/test/java/pt/psoft/g1/psoftg1/messaging/MessagingIntegrationTest.java` |
| Notification sent once for a lending of lms-lendings, dead-letter queue | `monolith/src/test/java/pt/psoft/g1/psoftg1/notificationmanagement/infrastructure/messaging/LendingEventsConsumerIT.java` |
| Experiment: stop lms-books, create a lending, restart lms-books, measure the convergence of the copy status | `services/lms-gateway/scripts/convergence.sh`; results in `docs/arqsoft/raw/39-messaging/<date>-<sha>/` |
| Reordered lending events: 200 create-then-return pairs, then a consistency check of lms-books and the copy replica (§8) | `services/lms-gateway/scripts/ordering-burst.py`; `docs/arqsoft/raw/39-messaging/2026-12-30-aa005c3-ordering/` (lms-books fix only), `docs/arqsoft/raw/39-messaging/2026-12-30-48d2ee5-ordering/` (both fixes) |
| Experiment runs of 30 December 2026 | `docs/arqsoft/raw/39-messaging/2026-12-30-81c4c93/` (images `4d92188`), `docs/arqsoft/raw/39-messaging/2026-12-30-68a3d16/`, `docs/arqsoft/raw/39-messaging/2026-12-30-7f75b3c/` |

### 7.1 Results of the convergence experiment

| Run | `POST /api/lendings` with lms-books stopped | Copy `LENT` in lms-books after the scale-up | Copy `AVAILABLE` after the return |
|---|---|---|---|
| `81c4c93` (images `4d92188`) | `201` | 17 s | 2 s |
| `68a3d16` | `201` | 18 s | 2 s |
| `7f75b3c` | `201` | 15 s | 1 s |

The lending service accepts the lending while lms-books has no running container. The `LendingCreated` event waits in `books.lendings` and lms-books applies it after its start; the convergence time is mainly the start time of lms-books. At the end of each run every queue is empty (`queues.txt`). Acceptance of #39: met.

Observations:

- The first run on `4d92188` was not valid. The script waited for the tasks with the desired state `running`, which drops to zero before the containers stop, so the lending was applied by a stopping container. Commit `81c4c93` waits until no lms-books container runs. The invalid run was not kept.
- While lms-books is stopped, `GET /api/books/{isbn}/copies` answers `500` through the gateway (the gateway cannot resolve `lms-books`), not `503`.

## 8. Known limits

- The `CreateReaderAccount` payload carries the password in clear text, because lms-authnusers validates the password rules on the clear value. The row stays in the `outbox` table of lms-readers and the message crosses the internal `messaging` network. Published outbox rows are not deleted yet.
- Ordering holds per publisher and per queue only (ADR 0006); the replicas rely on the source version, not on arrival order.
- The copy replica can be stale for the event latency. A lending created on a copy that lms-books has meanwhile marked `LOST` cannot be applied by lms-books and ends in `books.lendings.dlq`; no compensation is sent. The checks through commands validated by the data owner belong to the sagas (#41–#43).
- lms-library-process uses the kit since #41; the saga commands, replies and the `books.book.*` and `books.genre.merged` events are listed in `docs/arqsoft/saga-41-genre-consolidation.md`.
- The commands and replies of the lost copy saga (#43) and the `ReaderStatusChanged` event are listed in `docs/arqsoft/saga-43-lost-copy.md`.
- The commands, replies and the `ReaderStatusChanged` event of the membership closure saga (#42), and the outbox added to lms-authnusers for its replies, are listed in `docs/arqsoft/saga-42-membership-closure.md`.
- The kit is copied in each service (`shared.messaging`), as the issue asks; a change must be repeated in every copy.
- Fixed (commits `aa005c3` and `48d2ee5`): a lending created and returned within about one second left its copy `LENT` without an active lending. Two defects caused this.
  1. lms-books applied `LendingCreated` and `LendingReturned` in arrival order, and two lms-books replicas consume `books.lendings`, so the return could be applied first. lms-books now stores on each copy the number of the last lending that it applied (`book_copy.last_lending_number`). Lending numbers come from a database sequence in lms-lendings, and a copy can only be lent again after its previous lending is returned, so a newer lending of a copy always has a greater number. `LendingCreated` applies only when its lending is newer than the stored one. `LendingReturned` applies when its lending is the stored one or a newer one. A return that arrives first thus records its lending, and the late creation of the same lending is ignored. Events of older lendings are ignored. A lost copy still refuses both events. Alternatives that were not chosen: `occurredAt` (clock of the publishing replica, not a total order across two replicas) and a list of returned lendings per copy (more state for the same result).
  2. In lms-lendings, the copy replica (`lendings.replicas`) and the report projection (`lendings.reports`) both consume `CopyStatusChanged`, and both used one `processed_message` key (the message id). The second listener saw the event as already processed and skipped it, so the replica could keep `LENT` after lms-books announced `AVAILABLE`. The report projection now records its messages as `lendings.reports:<message id>` (`IdempotentConsumer.consume(consumer, body, handler)`). The other listeners keep the plain message id, so the existing rows stay valid. This defect also affected the copy replica in #39 and #43 whenever the report listener came first.

  Check: `services/lms-gateway/scripts/ordering-burst.py` creates and immediately returns 200 lendings with 8 readers in parallel through the gateway, waits 30 s, and compares the `LENT` copies of lms-books and of the copy replica with the active lendings. On `aa005c3` (fix 1 only) lms-books was consistent, but 2 copy replicas stayed `LENT`, and 24 in a second burst with statement logging on `lendings-db`, which located the second defect (that burst is not kept). On `48d2ee5`, two bursts of 200 pairs: 200 created, 200 returned, no copy `LENT` without an active lending in either service (`docs/arqsoft/raw/39-messaging/2026-12-30-48d2ee5-ordering/`). The copies left `LENT` by earlier runs were repaired once with SQL before the check (`repair.txt`).
- `CommandFailureRecoverer` (lms-readers, lms-authnusers) requeues a command whose handler was interrupted by a shutdown (commit `dad423d`). Before, the interruption counted as a failure: the participant answered `CommandFailed`, the saga compensated, and the redelivered command was then applied by the other replica.

## 9. Critical evaluation

### 9.1 What is validated

| Property | Result | Evidence |
|---|---|---|
| No lost effect while a consumer is down | Lending accepted with lms-books stopped; copy `LENT` 15–18 s after the restart; queues empty afterwards | §7.1; `docs/arqsoft/raw/39-messaging/2026-12-30-7f75b3c/` |
| No inconsistent effect under reordering | 2 × 200 create-and-return pairs, no copy `LENT` without an active lending | `docs/arqsoft/raw/39-messaging/2026-12-30-48d2ee5-ordering/` |
| Isolation under load | lms-books stopped for 60 s at 0.5 × Y: lending paths at most 0.01% errors | `performance/results/arq-avail-stop-books/2026-12-31-3decdbf/` |

### 9.2 Lessons from the defects

The three fixes in §8 (`aa005c3`, `48d2ee5`, `dad423d`) share one cause: the design assumed that at-least-once delivery and per-queue ordering were enough. With two replicas of a consumer on one queue, events of one entity can be applied out of order; with two consumers in one service, a message id is not a unique idempotency key; and a shutdown is not a failure of the command. None of the three defects was found by the unit tests or the contract tests (contracts.md §7); they were found by the ordering burst and the saga runs. Experiments with concurrency and restarts are therefore necessary evidence for this design, not optional ones.

### 9.3 Conditions of applicability

- The convergence time is the start time of the stopped owner (§7.1). Asynchronous messaging hides an outage from the client only when the client accepts that effect.
- The replicas rely on a monotonic version per entity (the lending number, §8). A new replica needs such a version; arrival order is not sufficient.
- One RabbitMQ instance (ADR 0005, R1): while it is down, the outboxes keep the messages, but no saga or replica progresses.

### 9.4 Risks and proposed improvements

| Risk | Proposed improvement | Status |
|---|---|---|
| Clear-text password in the `CreateReaderAccount` outbox row and message (§8) | Delete published outbox rows after a retention period, and send a one-time password-setting token instead of the password | Not implemented |
| A lending on a copy that is `LOST` ends in `books.lendings.dlq` without compensation (§8) | Validate the copy in a saga step owned by lms-books before the lending is accepted | Not implemented |
| The kit is copied per service (§8) | A shared library versioned with the services | Not implemented; the issue asks for the copy |
| Gateway answers `500` instead of `503` while lms-books has no container (§7.1) | Map the resolution failure to `503` in the gateway | Not implemented |
