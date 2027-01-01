# Glossary

## Delivery and quality

**Quality gate**
A pass/fail rule that a pipeline stage applies to a measured result. When the rule fails, the pipeline stops and later stages do not run.
_Avoid_: check, threshold (alone)

**Controlled failure**
A failure caused on purpose, in a reproducible way, to show that a quality gate blocks progression.
_Avoid_: broken build, red build

**Surviving mutant**
A mutant (a small, deliberate change to the code) that no test detects.
_Avoid_: missed mutation

**Equivalent mutant**
A surviving mutant whose behavior is the same as the original code, so no test can ever detect it.
_Avoid_: false survivor

**Image digest**
The content hash (`sha256:…`) that identifies one exact container image. Two images with the same digest are the same image.
_Avoid_: image ID, version

**Commit tag**
An image tag equal to the full commit SHA that produced the image. A commit tag must always point to the same image digest.
_Avoid_: version tag, release tag

**Moving tag**
An image tag that is allowed to point to a new image digest over time, for example the branch name.
_Avoid_: latest, floating tag

**Smoke test**
A short set of essential requests, run against a service right after it is deployed to an environment. When a smoke test fails, the pipeline stops and later environments are not deployed.
_Avoid_: sanity check, health check (alone)

**Promotion**
The move of one image digest from staging to prod. In auto promotion (`PROMOTION=auto`, service A), the passed staging smoke test is enough. In approval promotion (`PROMOTION=approval`, service B), a release approver must also accept the release after a notification.
_Avoid_: release (alone), push to prod

**Release approver**
A person listed in `RELEASE_APPROVERS` who may accept or reject the approval promotion of service B. A rejection or a time-out aborts the build before prod.
_Avoid_: reviewer, admin

**Digest check**
The check, after a deploy to prod, that the service specification and every running task use the image digest that the pipeline published.
_Avoid_: image check, version check

**prod tag**
The moving tag `prod`, set to an image after its prod smoke test passes. It identifies the last image accepted in prod and serves as the fallback image.
_Avoid_: latest, release tag

**Automatic rollback**
The return of a production service to its previous version, started by Docker Swarm without a human action after 3 failed health checks during an update.
_Avoid_: revert, redeploy

**Dark launch**
The deployment of a new feature to prod behind a feature flag that is off, so that the code runs in prod but no user can reach it.
_Avoid_: hidden release, soft launch

**Kill switch**
A feature flag that turns a feature off in a running environment, without a redeploy.
_Avoid_: toggle (alone), circuit breaker

**Rolling update**
The replacement of the instances of one application service by a new task specification, one instance at a time, by Docker Swarm (`update_config` of the `x-app-deploy` anchor: `parallelism: 1`, `order: start-first`, `monitor: 30s`, `failure_action: rollback`). QS-AVAIL-02 measures requests during a rolling update (`docs/adr/0010-script-driven-elasticity-and-swarm-rolling-update.md`, `docs/arqsoft/improvements/U6-rolling-update.md`).
_Avoid_: redeploy, blue-green (a different strategy)

**Contract gate (arqsoft-ci)**
The Jenkins job `arqsoft-ci` (`infra/ci/arqsoft/Jenkinsfile`), which runs `infra/contracts/arq-pacts.sh` to verify every consumer-driven contract of the ARQSOFT services at one commit and fails the build when a provider breaks a contract (`docs/arqsoft/improvements/U7-ci-contract-gate.md`). It is a quality gate for QS-COMPAT-01 and QS-COMPAT-02.
_Avoid_: contract test (alone), can-i-deploy (one step of the gate)

**Flags as code**
The definition of the feature flags of each environment in versioned files that a script applies to the flag server, instead of manual changes in its user interface.
_Avoid_: flag config, manual flags

## Environments and hosting

**Environment**
One isolated, complete copy of the system: dev, staging or prod. Each environment has its own data, networks and secrets.
_Avoid_: stage (that is a pipeline step), server

**Remote host**
The Docker server, away from the CI server, that runs all environments.
_Avoid_: VM, target, cluster

**Stand-in host**
A Docker server on the CI machine, reached only over SSH like a remote host, used while no remote host is available. A stand-in host is never a remote host.
_Avoid_: fake remote, local remote, remote host (for the stand-in)

**Application service**
A service that contains the business code of the library system, for example lms-books or lms-authnusers. Databases and message brokers are not application services.
_Avoid_: microservice (when infrastructure is included), container

**Instance**
One running copy of an application service in an environment. Staging and prod run at least two instances of each application service.
_Avoid_: replica (outside orchestration config), node, pod

**Task replacement**
The stop of an unhealthy instance and the start of a new one by Docker Swarm after the health check fails `retries` times. On a CPU-saturated host, task replacement removes capacity instead of adding it (`docs/arqsoft/improvements/U1-U3-login-capacity.md` §1).
_Avoid_: restart (alone), crash

**CPU reservation**
The Swarm setting `resources.reservations.cpus`, which guarantees CPU time to each instance of a service. Only lms-authnusers reserves CPU (`cpus: "1.0"`, `memory: 512M`); no service has a CPU limit (`docs/adr/0010-script-driven-elasticity-and-swarm-rolling-update.md`).
_Avoid_: CPU limit (that caps use, a reservation guarantees it), quota

**Service A**
The application service that goes to prod with no manual step. A label for an approval mode, not a service name.
_Avoid_: first service

**Service B**
The application service that goes to prod only after a notified person approves it.
_Avoid_: second service

**lms-arq / lms-mono**
The two Docker Swarm stacks of the ARQSOFT evaluation. `lms-arq` (`infra/stack/arqsoft.yml`) runs the microservice architecture; `lms-mono` (`infra/stack/monolith.yml`) runs the monolith baseline. Both are separate from the dev, staging and prod environments.
_Avoid_: new stack, old stack

**Scaling script**
The script `infra/ci/scale.sh`, which changes the instance count of one application service from measured load: one instance more when p95 latency stays above its limit, one instance less when the request rate stays below 0.5 × Y, between a minimum and a maximum count.
_Avoid_: autoscaler, HPA

## Evaluation

**Quality scenario**
A measurable statement of one quality requirement: source, stimulus, artifact, environment, response and response measure.
_Avoid_: requirement (alone), use case

**Capacity knee**
The lowest request rate at which a system stops meeting its latency or error limit.
_Avoid_: max load, breaking point

**Y**
The request rate, per second, equal to the capacity knee of the baseline. It separates normal demand from high demand.
_Avoid_: threshold, peak value

**High demand**
A load above Y.
_Avoid_: peak (alone), stress

**Normal load**
A constant arrival rate of 0.5 × Y.
_Avoid_: low load, average load

**Hot path**
A request path that carries most of the load of a scenario, for example `GET /api/books/{isbn}` or `POST /api/lendings`. A hot path may cross at most one extra hop compared with the monolith.
_Avoid_: critical path, main flow

**Peak profile**
The shared load shape: a rise to 1.5 × Y, a hold, a fall to 0.2 × Y and a second hold.
_Avoid_: load pattern, ramp

**Baseline**
The identified version that later versions are compared against: the monolith for architecture claims, the supplied services for delivery claims.
_Avoid_: before, original

**Measurement protocol**
The fixed rules for every measurement: metrics, tools, data, warm-up, repetitions, acceptance criteria and where raw results go. It is written before any campaign runs.
_Avoid_: test plan, methodology

**Campaign**
One automated, repeated set of measurement runs that follows the measurement protocol with one fixed load profile.
_Avoid_: test run, benchmark

**Run**
One measured k6 execution inside a campaign. A campaign has three runs; the median and the minimum and maximum are reported.
_Avoid_: test, iteration

**Warm-up**
A period of constant load before the measured runs, not counted in any result, so that caches, connection pools and the JIT compiler reach a steady state.
_Avoid_: ramp, burn-in

**Gap**
The longest interval without a successful response during the load phase of a run, measured between consecutive successful samples. The availability scenarios accept no gap longer than 5 s.
_Avoid_: downtime, outage

## Architecture

**Strangler Fig**
The migration pattern in which new services take over the features of the monolith one at a time behind a gateway, while the monolith keeps the features not yet moved.
_Avoid_: big-bang rewrite, migration (alone)

**Experience API / Process API / System API**
The three API-led layers. The experience API (lms-gateway) is the single entry point for clients. The process API (lms-library-process) composes several system services in one operation. A system API (lms-books, lms-readers, lms-lendings, lms-authnusers) owns one domain and its data. Single-service paths bypass the process API.
_Avoid_: frontend API, backend, orchestration service

**Operation resource**
The resource `/api/v1/operations/{id}` that shows the current state of one saga. The process API returns its location with a 202 response when no outcome is known in time.
_Avoid_: job, task, status endpoint

**Saga outcome wait**
The bounded wait of the process API for the outcome of a saga it has started: at most 5 s, by reading the saga state every 100 ms. The answer is 200 (completed), 409 (rejected or compensated) or 202 with the operation resource.
_Avoid_: timeout, long polling

**Orchestrated saga**
A sequence of local transactions in several services, where one orchestrator (lms-library-process) sends each step as a command, waits for the reply and, on failure, sends the compensations in reverse order.
_Avoid_: distributed transaction, choreography

**Compensation**
A local transaction that semantically undoes an earlier saga step, for example `RestoreLostCopy` for `MarkCopyLost`. A compensation is idempotent and does not erase history.
_Avoid_: rollback (for sagas), undo

**Soft state**
A visible intermediate state that a saga step sets so that other requests see the operation in progress and a compensation can still restore the previous state, for example a `MERGED` genre or a suspended reader.
_Avoid_: lock, pending flag

**Command rejected / Command failed**
The two failure replies of a saga participant. `CommandRejected` means that a business rule refuses the command. `CommandFailed` means that the handler failed 3 times for a technical reason; the command also goes to the dead-letter queue.
_Avoid_: error reply, exception

**Replica**
A local, read-only copy of data owned by another service, fed by its events. lms-lendings keeps a copy replica (status of each book copy) and a reader replica (membership status of each reader). A replica is not an instance.
_Avoid_: cache, mirror

**Book-read cache**
The bounded in-memory response cache of each lms-books instance for `GET` book reads (`BookReadCacheFilter`, `BookReadCacheConfig`: at most 20,000 entries, kept 60 s). A catalogue write or a book event evicts the affected entries (`docs/arqsoft/improvements/U2-read-path.md`). It is not shared between instances.
_Avoid_: replica, read model

**Source version**
The `@Version` of the source aggregate, carried by each event and stored by the replica. The replica ignores an event older than the state it holds, so arrival order does not matter.
_Avoid_: timestamp, sequence number

**Transactional outbox**
A table in the database of a service to which a message is written in the same transaction as the business change. A message is therefore sent if and only if the change commits.
_Avoid_: event log, queue table

**Outbox poller**
The scheduled task in every instance that claims unpublished outbox rows (`FOR UPDATE SKIP LOCKED`), publishes them with publisher confirms and marks them as published.
_Avoid_: relay (alone), publisher

**Processed message**
A row in the table `processed_message` with the id of a message already handled. An idempotent consumer checks and stores this id in the same transaction as its effect, so a duplicate delivery has no effect.
_Avoid_: dedup cache, ack log

**Message envelope**
The JSON structure of every message: `messageId`, `correlationId`, `type`, `version`, `occurredAt` and `payload`.
_Avoid_: wrapper, header

**Dead-letter queue**
The queue `<queue>.dlq` that receives a message that its consumer could not read or handle after 3 attempts. An operator inspects and moves these messages.
_Avoid_: error queue, DLX (for the queue)

**Read model**
The MongoDB data of lms-lendings that answers the lending reports. Events update it; no request writes to it directly.
_Avoid_: report database, view

**Lending fact**
One document of the collection `lending_facts`: one lending, already joined with the description of its book. Each report is one aggregation over these documents.
_Avoid_: report row, counter

**Read model rebuild**
The recreation of every lending fact from the write-side data of lms-lendings, started by an ADMIN request or at startup.
_Avoid_: replay, reindex

**Staleness**
The time from the commit of a source change to its visibility in a report of the read model.
_Avoid_: lag, delay

**Convergence**
The moment when every replica and every read model shows the state of the last committed change, after the messages in transit are delivered.
_Avoid_: sync, consistency (alone)

**Consumer-driven contract**
A test artefact (pact) in which a consumer states the requests or messages it depends on; the provider verifies it against its real code before deployment.
_Avoid_: API spec, schema

**Pacticipant**
A named consumer or provider registered in the Pact Broker, for example one message consumer of one service.
_Avoid_: participant, client

## Domain

**Book copy**
One physical copy of a book, identified by `copyId`, with a status: `AVAILABLE`, `LENT` or `LOST`. A lending always refers to one copy.
_Avoid_: book (for the copy), item

**Membership status**
The state of the membership of a reader: `ACTIVE`, `BLOCKED` or `CLOSED`. Only an `ACTIVE` reader can borrow.
_Avoid_: account status, reader state

**Lost lending**
A lending closed with the outcome `LOST`: the return date is the day of the loss report, and the copy is marked `LOST`.
_Avoid_: missing lending, cancelled lending
