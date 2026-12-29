# Consumer-driven contracts for messages and HTTP (issue #44)

This document describes the consumer-driven contract (CDC) tests of `lms-arq`. They show, without running the services together, that each service produces and consumes the events, commands and HTTP responses that its counterparts expect. They are the tactic of ASR-COMPAT for QS-COMPAT-01 (a breaking change fails provider verification) and QS-COMPAT-02 (an additive change passes). The messaging topology and the envelope are described in `messaging.md` (#39).

## 1. Approach

| Element | Choice |
|---|---|
| Tool | Pact JVM 4.6.15, JUnit 5, Pact specification V4 |
| Message contracts | Asynchronous message pacts (`MessagePactBuilder`) for every event and command of `messaging.md` §1 with a consumer among the services |
| HTTP contracts | Synchronous HTTP pacts from `lms-gateway` to each system API, on paths that keep the v1 contract of the monolith |
| Consumer side | The consumer test builds the expected envelope and hands the example message to the real listener (`ReplicaEventsListener`, `LendingEventsListener`, `AccountCommandsListener`) through the real `IdempotentConsumer` and `MessageCodec`; it then checks the effect on the mocked collaborator. The gateway test starts the real gateway with the route of the provider pointed at the Pact mock server and sends the request through it. |
| Provider side, messages | `@PactVerifyProvider` methods drive the production code that writes the message (`BookCopyServiceImpl`, `ReaderServiceImpl`, `LendingEventsOutboxWriter`) with a real `Outbox` and `MessageCodec`, and return the envelope stored in the `outbox` row with its exchange and routing key as metadata. No envelope is assembled by hand. |
| Provider side, HTTP | The provider test starts the service (`@SpringBootTest`, random port, messaging off) and replays the request; provider states stub the application service or create the data through it. The JWT decoder is replaced by a mock that returns a token with the role the path requires, because token validation is not part of the contract. |
| Pacticipants | One per service, named after the service: `lms-gateway`, `lms-books`, `lms-readers`, `lms-lendings`, `lms-authnusers` |
| Pact files | Written by the consumer test into `services/<provider>/src/test/resources/pacts/` and versioned with the code, so that `./mvnw verify` of a provider verifies the current consumer pacts without a broker |
| Broker | The existing Pact broker of #50 (`infra/jenkins/docker-compose.yml`, `http://localhost:9292` from the host) |
| Version and branch | Consumer and provider version = full commit SHA; branch = Git branch; verification results are published |

The pacticipant names do not use the prefix `<service>-` of the ODSOFT contracts (`lms-books-book-events-consumer`, …). `infra/ci/pact-broker.sh` selects the pacticipants of a service by that prefix for `can-i-deploy` and `record-deployment` in the Jenkins pipelines of lms-books and lms-authnusers. Those pipelines do not verify the ARQSOFT pacts, so a pacticipant with that prefix would block them. The ARQSOFT pacticipants are therefore outside the ODSOFT gate, which is out of scope of this issue.

```mermaid
flowchart LR
  subgraph consumer[Consumer service]
    CT[Consumer test<br/>real listener or real gateway]
  end
  subgraph provider[Provider service]
    PF[(src/test/resources/pacts)]
    PT[Provider test<br/>real outbox writer or real HTTP API]
  end
  B[(Pact broker)]
  CT -- writes pact --> PF
  PF -- read in ./mvnw verify --> PT
  PF -- arq-pacts.sh publish, version = SHA --> B
  B -- BrokerContractVerification --> PT
  PT -- verification result, version = SHA --> B
```

## 2. Message contracts

| Message | Exchange, routing key | Producer (provider) | Consumer | Interaction | Consumer test | Provider code under test |
|---|---|---|---|---|---|---|
| `CopyCreated` | `lms.events`, `books.copy.created` | lms-books | lms-lendings (`lendings.replicas`) | `a CopyCreated event` | `CopyEventsContractTest` | `BookCopyServiceImpl.create` |
| `CopyStatusChanged` | `lms.events`, `books.copy.status-changed` | lms-books | lms-lendings | `a CopyStatusChanged event` | `CopyEventsContractTest` | `BookCopyServiceImpl.lend` |
| `ReaderRegistered` | `lms.events`, `readers.reader.registered` | lms-readers | lms-lendings | `a ReaderRegistered event` | `ReaderEventsContractTest` | `ReaderServiceImpl.create` |
| `ReaderUpdated` | `lms.events`, `readers.reader.updated` | lms-readers | lms-lendings | `a ReaderUpdated event` | `ReaderEventsContractTest` | `ReaderServiceImpl.update` |
| `CreateReaderAccount` | `lms.commands`, `users.account.create` | lms-readers | lms-authnusers (`authnusers.accounts`) | `a CreateReaderAccount command` | `AccountCommandsContractTest` | `ReaderServiceImpl.create` |
| `LendingCreated` | `lms.events`, `lendings.lending.created` | lms-lendings | lms-books (`books.lendings`) | `a LendingCreated event` | `LendingEventsContractTest` | `LendingEventsOutboxWriter.on` |
| `LendingReturned` | `lms.events`, `lendings.lending.returned` | lms-lendings | lms-books | `a LendingReturned event` | `LendingEventsContractTest` | `LendingEventsOutboxWriter.on` |

Every message pact describes the whole envelope and the part of the payload that the consumer reads:

| Field | Rule in the pact | Reason |
|---|---|---|
| `messageId` | UUID | The idempotent consumer keys `processed_message` on it |
| `correlationId` | Any string | Saga ids and event ids have different forms |
| `type` | Exact value | The listeners dispatch on it |
| `version` | Integer | Contract version of the payload; additive changes keep `1` |
| `occurredAt` | ISO-8601 UTC instant | Read as `Instant` by `MessageCodec` |
| `payload.*` | Type match (`stringType`, `integerType`) or a regular expression for enumerations and numbers with a format (`status`, `readerNumber`, `lendingNumber`) | The consumer depends on the presence and type of a field, not on the example value |
| Metadata `exchange`, `routingKey` | Exact value | The consumer queue is bound to that routing key; a renamed key would leave the queue empty |

Each pact lists only the fields its consumer reads. lms-books, for example, reads `lendingNumber` and `copyId` of a lending event, while the producer also sends the dates and contacts used by the monolith.

## 3. HTTP contracts

| Path (v1) | Provider | Interaction | Provider state | Response elements in the pact |
|---|---|---|---|---|
| `GET /api/books/{isbn}` | lms-books | `a request for a book by ISBN` | `the book 9782826012092 exists` | 200, `ETag`, `isbn`, `title`, `genre`, `description`, `authors[]` |
| `GET /api/readers/{year}/{seq}` | lms-readers | `a request for a reader by reader number` | `the reader 2026/7 exists` | 200, `ETag`, `readerNumber`, `email`, `fullName`, `phoneNumber`, `membershipStatus` |
| `GET /api/lendings/{year}/{seq}` | lms-lendings | `a request for a lending by lending number` | `the lending 2025/4242 exists` | 200, `ETag`, `Content-Type: application/hal+json`, `lendingNumber`, `bookTitle`, `startDate`, `limitDate` |
| `POST /api/public/login` | lms-authnusers | `a login with valid credentials` | `the reader account manuel@gmail.com exists` | 200, `Authorization` header with the token, `username`, `fullName` |

The consumer of these contracts is `lms-gateway`, on behalf of the clients of the monolith. Each consumer test (`BooksApiContractTest`, `ReadersApiContractTest`, `LendingsApiContractTest`, `AuthnUsersApiContractTest`) proves that the gateway forwards the v1 path, the `Authorization` header and the body unchanged and returns the `ETag` and the body of the provider. The provider test proves that the system API still answers that path with that shape. The full list of v1 paths and their owners stays in `LegacyPathRoutingTest`; the pacts cover one representative read per system API and the login.

## 4. Compatibility rule

| Change in a provider | Expected result | Evidence |
|---|---|---|
| New field in a payload or a response (additive) | Verification passes; consumers ignore unknown fields (Jackson 3 default `FAIL_ON_UNKNOWN_PROPERTIES = false`; Pact allows extra keys) | `docs/arqsoft/demo/arq-contract-additive.patch` adds `available` to `CopyPayload`: `BooksContractTest` passes |
| Renamed or removed field used by a consumer | Verification fails | `docs/arqsoft/demo/arq-contract-break.patch` renames `CopyPayload.title` to `bookTitle` and updates the own unit test of lms-books: `BookCopyServiceImplTest` passes, `BooksContractTest` fails with `$.payload Actual map is missing the following keys: title` |
| Renamed or removed field that a client needs | Only in a new version (`/api/v2/...` for HTTP, a new `type` or `version` for messages) | Rule of `docs/P2-ORCHESTRATION.md` §2 and QS-COMPAT-03 |

The break case also shows why the contract is needed: lms-lendings would read the renamed message without an error and store a copy replica without a title, because unknown fields are ignored and a missing field becomes `null`. Only the provider verification reveals the change before deployment.

## 5. Running

| Command (from the service folder) | Effect |
|---|---|
| `./mvnw verify` | Runs every `*ContractTest` with the other tests: consumer tests rewrite the pacts of their providers; provider tests verify the pacts in their own `src/test/resources/pacts` |
| `./mvnw test -Dtest='**/contracts/*ContractTest'` | Contract tests only |
| `infra/contracts/arq-pacts.sh [output-dir]` (from the repository root, with `PACT_BROKER_USERNAME` and `PACT_BROKER_PASSWORD` set, for example `set -a; . infra/jenkins/.env; set +a`) | Runs the contract tests of all five services, publishes every pact with version = commit SHA and branch = Git branch, runs `<Service>BrokerContractVerification` of each provider against the broker with `pact.verifier.publishResults=true`, and asks `can-i-deploy` for the five pacticipants at that SHA. Evidence goes to `docs/arqsoft/raw/44-contracts/<date>-<short-sha>/` |

`<Service>BrokerContractVerification` extends the provider test, replaces the pacts folder by the broker and selects the consumer versions `mainBranch`, `matchingBranch` and `deployedOrReleased`, like the ODSOFT provider tests. Its name does not match the default Surefire patterns, so it runs only when named, and `./mvnw verify` needs no broker.

## 6. Evidence

| Run | Result | Location |
|---|---|---|
| `./mvnw verify` of each service on `child/44` (all tests, including Testcontainers) | gateway 48, authnusers 54, books 109, readers 93, lendings 233 tests; no failure | — |
| `arq-pacts.sh` on `0b43922` (branch `child/44`) | Local contract tests pass; 8 pacts published with version = SHA; the 4 providers verify the broker pacts and publish the results; `can-i-deploy` for the 5 pacticipants at that SHA: yes | `docs/arqsoft/raw/44-contracts/2026-12-29-0b43922/` |
| `arq-pacts.sh` on `a9fa160`, a throwaway local branch `demo/arq-contract-break` with `arq-contract-break.patch` applied | `BookCopyServiceImplTest` passes; `BooksContractTest` and `BooksBrokerContractVerification` fail on `a CopyCreated event` and `a CopyStatusChanged event` with `$.payload Actual map is missing the following keys: title`; the failed result is published; `can-i-deploy`: no, for `lms-lendings` → `lms-books` | `docs/arqsoft/raw/44-contracts/2026-12-29-a9fa160-contract-break/` |
| Additive change (`arq-contract-additive.patch`) | `BooksContractTest` passes | Local run, §4 |

The broker verification runs more interactions than the local one (for example 9 instead of 3 for lms-books), because the selectors also return the pacts of earlier versions on the same branch. The reports keep only the text output of Surefire: the XML reports list the system properties of the run, which include the broker credentials.

## 7. Coverage and limits

| Property | Covered by a pact | Where it is covered instead |
|---|---|---|
| Envelope fields, payload fields and types read by each consumer | Yes | — |
| Exchange and routing key of each message | Yes, as metadata produced from the `outbox` row | — |
| The consumer can process the message (decoding, dispatch on `type`, effect) | Yes, consumer tests call the real listener | — |
| HTTP path, method, status, headers and body shape of the v1 paths used through the gateway | Yes, for one read per system API and the login | `LegacyPathRoutingTest` for the routing of every v1 path |
| Queue declarations, bindings and dead-letter queues | No: a message pact has no broker | `MessagingIntegrationTest` of each service (Testcontainers RabbitMQ) |
| Delivery (at least once), relay with publisher confirms, duplicates | No: a pact checks one message in isolation | `MessagingIntegrationTest`, `IdempotentConsumerTest` |
| Ordering between messages and the source-version rule of the replicas | No: each interaction is independent | `ReplicaUpdaterTest`, `messaging.md` §8 |
| Timing and staleness (event latency, convergence) | No | `services/lms-gateway/scripts/convergence.sh` (#39), read-model staleness in #40 |
| Semantics of a value (for example, a correct title for the copy) | Only the type and format | Unit tests of the producers |
| Authentication and authorization of the HTTP paths | No: the provider test replaces the JWT decoder | Controller integration tests of each service |
| Saga commands and replies of lms-library-process (#41–#43) and `ReaderStatusChanged` | Not yet: their message types are added by those issues | The same pattern applies: a consumer test per command handler and per reply, a `@PactVerifyProvider` method per message |
| Lending events consumed by the monolith (`monolith.notifications`) | No: the monolith is outside the services of this issue | `LendingEventsConsumerIT` of the monolith |
| `LendingRenewed`, `LendingOverdue` | No service consumer: only the monolith reads them | Same as above |

A pact is a set of examples. It proves that a provider can produce each message and response the consumer expects, and that the consumer can process them. It does not prove that the message is sent at the right moment, sent once, delivered, or delivered in order; those properties are covered by the integration tests and experiments listed above.
