# To-be Architecture Views (ARQSOFT Project 2)

These views show the target microservice architecture decided in `docs/arqsoft/add.md`. All views come from one draw.io source, `lms-arq-views.drawio`. Each page is exported to one PNG file. Every view uses the same fill colour per layer: experience (blue), process (green), system (yellow), legacy (purple) and infrastructure (grey).

| View | PNG | Source page | Content |
|---|---|---|---|
| C4 Level 1: system context | `c4-l1-context.png` | 1, "C4 L1 Context" | The librarian and the reader use the LMS through HTTPS. |
| C4 Level 2: containers | `c4-l2-containers.png` | 2, "C4 L2 Containers" | The API-led layers, the database of each service, the MongoDB read model and RabbitMQ as the only service-to-service connector (add.md §2.3, §3.3, §4.1). |
| C4 Level 3: lms-lendings | `c4-l3-lms-lendings.png` | 3, "C4 L3 lms-lendings" | The write side with the outbox, the saga command handler, the replicas of copy and reader status, and the CQRS projection to MongoDB (add.md §3.2, §5.2, §6.2). |
| C4 Level 3: lms-library-process | `c4-l3-lms-library-process.png` | 4, "C4 L3 lms-library-process" | The saga orchestrator with the 5 s outcome waiter, the saga repository, the outbox poller and the reply listener (add.md §4.2). |
| Sequence: #41 genre consolidation | `seq-41-genre-consolidation.png` | 5, "Saga 41 genre consolidation" | The happy path, the rejection of `ConsolidateGenre`, the compensation with `RevertGenreConsolidation`, and the 202 response with the operation resource. |
| Sequence: #42 membership closure | `seq-42-membership-closure.png` | 6, "Saga 42 membership closure" | The happy path, the rejection for active loans, the compensation in reverse order after a `DisableUser` failure, and the 202 response with the operation resource. |
| Sequence: #43 lost book copy | `seq-43-lost-copy.png` | 7, "Saga 43 lost copy" | The happy path, the rejection for a loan that is not active, the compensation after a `BlockReader` failure, and the 202 response with the operation resource. |
| Event flow | `flow-events.png` | 8, "Events flow" | The delivery path of every message (outbox, poller, exchange, queue, idempotent consumer, DLQ after 3 retries), and the publishers, routing keys, consumer queues and consumers of `lms.events` (add.md §4.1, §4.3). |
| Command flow | `flow-commands.png` | 9, "Commands flow" | The commands that `lms-library-process` sends to each system service through `lms.commands`, with the consumer queue and the routing key of each command, and the replies on `process.replies`. |
| Deployment | `deployment-lms-arq.png` | 10, "Deployment" | The Swarm stack `lms-arq` on the stand-in host, with the instance count of each service, the broker and the databases (add.md §6.2). |

To export a page again, run from the repository root (page numbers start at 1):

```sh
~/Applications/draw.io.app/Contents/MacOS/draw.io -x -f png -s 2 -b 10 -p <page> -o docs/arqsoft/views/<name>.png docs/arqsoft/views/lms-arq-views.drawio
```

Notes on elements that `add.md` does not name:

- The component names inside lms-lendings and lms-library-process are design-level names, not class names.
- The report paths are `/api/books/top5`, `/api/genres/lendingsPerMonthLastTwelveMonths` and `/api/genres/lendingsAverageDurationPerMonth` (`docs/arqsoft/cqrs-read-model.md`).
- The command, reply, routing key and queue names come from `docs/arqsoft/messaging.md` and the saga documents (`saga-41-genre-consolidation.md`, `saga-42-membership-closure.md`, `saga-43-lost-copy.md`).
- The service names, database names and replica counts of the deployment view come from `infra/stack/arqsoft.yml`. `ARQ_REPLICAS` is 2 by default.
