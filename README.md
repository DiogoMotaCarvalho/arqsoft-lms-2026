# LMS — ARQSOFT + ODSOFT 2026-2027

Library Management System. P1 delivered a configurable monolith. P2 evolves it into independently
deployable services. Course requirements, rubrics and open questions: [`docs/P2-CONTEXT.md`](docs/P2-CONTEXT.md).
Work is tracked as GitHub issues, labelled `class:ARQSOFT` or `class:ODSOFT`.

## Layout and ownership

| Path | Content | ARQSOFT | ODSOFT |
|---|---|---|---|
| `monolith/` | P1 LMS (baseline). Still holds readers, lendings, notifications. Own Maven build and P1 Jenkinsfiles in `monolith/jenkins/`. | Baseline for comparison; source for extracting new services | P1 pipeline (unchanged behavior) |
| `services/lms-books/` | Supplied service: books, authors, genres | Evolve (ADD, patterns, user stories) | Pipeline, image, rollout, release |
| `services/lms-authnusers/` | Supplied service: authentication, users | Evolve (membership closure story) | Pipeline, image, rollout, release |
| `services/<new>/` | Services extracted from `monolith/` (e.g. readers, lendings) | Design and implement | Deliver like the supplied ones |
| `infra/` | Compose / Swarm stacks per environment (dev, staging, prod), Traefik, broker, scaling and rollback scripts | Deployment view, instance counts | Owner |
| `performance/load/` | Load profiles and scripts (shared) | Baseline vs changed experiments | Automated campaigns in staging |
| `performance/resilience/` | Failure, update and elasticity scripts (shared) | Bounded experiments | Automated, repeatable campaigns |
| `performance/results/` | Raw results and summaries, named by version | Evidence | Evidence |
| `docs/arqsoft/` | ASR, quality scenarios, ADD log, ADRs, views, traceability | Owner | – |
| `docs/odsoft/` | Measurement protocol, pipeline and environment decisions, campaign reports | – | Owner |
| `docs/p1/` | P1 documentation (frozen) | – | – |

Each service is an independent Maven project with its own pipeline and image, so it can be built,
versioned and deployed alone.

## Provenance

`git tag p2-supplied-baseline` marks the import. The supplied services were added with
`git subtree` and keep their original history and authorship:

| Path | Source | Commit |
|---|---|---|
| `services/lms-books` | `https://bitbucket.org/nunopsilva/lms-books` (master) | `53be580` |
| `services/lms-authnusers` | `https://bitbucket.org/nunopsilva/lms-authnusers` (master) | `baec33b` |

Compare any change with the baseline: `git diff p2-supplied-baseline -- services/lms-books`.

## Build

| Project | JDK | Command |
|---|---|---|
| `monolith/` | 17+ | `cd monolith && ./mvnw verify` |
| `services/lms-books` | 21 | `cd services/lms-books && ./mvnw package` |
| `services/lms-authnusers` | 21 | `cd services/lms-authnusers && ./mvnw package` |

The `.mvn/` wrapper folder in each service was added on top of the supplied code (Maven 3.9.6).
Plugin and library versions come from the Spring Boot 3.2.5 parent; only libraries outside its BOM
(Pact, MapStruct, springdoc, sanitizer) pin a version. Pact broker credentials are read from the
`PACT_BROKER_USERNAME` and `PACT_BROKER_PASSWORD` environment variables; override the broker
with `-DPACT_BROKER_URL=...`.
If your global `~/.m2/settings.xml` points to a private mirror, build with
`./mvnw -s ~/.m2/settings-central.xml ...` (a file containing only `<settings/>`). Runtime setup
(Postgres, RabbitMQ) is in each service's `README.txt` and compose files.

P1 Jenkins jobs must use the script paths `monolith/jenkins/Jenkinsfile.{ci,pp,prod}`
(see `monolith/deploy/README.md`).
