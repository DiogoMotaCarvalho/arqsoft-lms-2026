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
with `-DPACT_BROKER_URL=...`. The shared broker starts with Jenkins (see Setup and
[`docs/odsoft/contracts/README.md`](docs/odsoft/contracts/README.md)).
If your global `~/.m2/settings.xml` points to a private mirror, build with
`./mvnw -s ~/.m2/settings-central.xml ...` (a file containing only `<settings/>`). Runtime setup
(Postgres, RabbitMQ) is in each service's `README.txt` and compose files.

P1 Jenkins jobs must use the script paths `monolith/jenkins/Jenkinsfile.{ci,pp,prod}`
(see `monolith/deploy/README.md`).

## Setup

This section starts the local Jenkins (`infra/jenkins/`) on a new machine. The pipelines build, scan and publish the service images to GHCR. Nothing in the setup depends on one machine: all machine-specific values are in `infra/jenkins/.env`.

### Prerequisites

| Tool | Version | Note |
|---|---|---|
| Docker Desktop, or Docker Engine with the Compose plugin | Compose v2.23.1 or later | Compose reads the GHCR tokens as secrets from environment variables. Earlier versions do not support this. Check with `docker compose version`. |
| Git | any | |
| JDK | 21 | Only to run Maven on your machine. Jenkins has its own JDK. |

### 1. Clone and create `.env`

```bash
git clone https://github.com/DiogoMotaCarvalho/arqsoft-lms-2026.git
cd arqsoft-lms-2026/infra/jenkins
cp .env.example .env
```

Edit `.env`. Git ignores this file. Do not commit it.

| Variable | Value |
|---|---|
| `JENKINS_ADMIN_ID` | Jenkins admin user name, for example `admin`. |
| `JENKINS_ADMIN_PASSWORD` | A new password, for example the output of `openssl rand -hex 12`. |
| `GHCR_PUSH_USER`, `GHCR_PULL_USER` | Your GitHub user name. |
| `GHCR_PUSH_TOKEN`, `GHCR_PULL_TOKEN` | Your two tokens (step 2). |
| `GHCR_NAMESPACE` | The GHCR owner of the images, in lowercase (step 3). |
| `GIT_REPO_URL` | The repository that Jenkins builds. Change it only for a fork. |
| `DOCKER_GID` | `0` on Docker Desktop. On Linux, the group of the Docker socket (step 4). |
| `PACT_BROKER_USERNAME`, `PACT_BROKER_PASSWORD` | Basic-auth user and a new password for the Pact Broker, for example `pact-ci` and the output of `openssl rand -hex 16`. |
| `PACT_BROKER_DB_USER`, `PACT_BROKER_DB_PASSWORD` | The broker database user and a new password. |

### 2. Create the two GHCR tokens

Each person uses their **own** tokens. Never share a token, and never paste it in a chat, an issue, a commit or a log. Put it only in `infra/jenkins/.env`.

1. On GitHub, open **Settings → Developer settings → Personal access tokens → Tokens (classic)**.
2. Click **Generate new token → Generate new token (classic)**.
3. Push token: note `lms-ci-ghcr-push`, an expiry date (90 days or less), scope **`write:packages`** only. GitHub also selects `read:packages`. Do not select `repo`.
4. Click **Generate token**. Copy the value to `GHCR_PUSH_TOKEN` in `.env`.
5. Pull token: generate a second classic token, note `lms-ci-ghcr-pull`, scope **`read:packages`** only. Copy it to `GHCR_PULL_TOKEN`.

GHCR does not accept fine-grained tokens for packages, so the tokens must be classic.

### 3. Choose the image namespace

The images are `ghcr.io/<GHCR_NAMESPACE>/lms-books` and `ghcr.io/<GHCR_NAMESPACE>/lms-authnusers`. Your push token can only write to a namespace that you own or where you have write access to the packages.

| Case | `GHCR_NAMESPACE` |
|---|---|
| You publish to your own account | Your GitHub user name in lowercase. |
| You publish to the owner's packages | `diogomotacarvalho`. The owner must give your account write access in each package (**Package settings → Manage access**). |

You do not need to change the Jenkinsfiles. JCasC gives `GHCR_NAMESPACE` to every build, and the Jenkinsfiles build the image name from it. A new package is created on the first push. Check that it is private in **Your profile → Packages**.

### 4. Linux only: Docker socket group

Jenkins uses the Docker daemon of the host through `/var/run/docker.sock`. On Linux, give the group of the socket to `DOCKER_GID`:

```bash
stat -c %g /var/run/docker.sock
```

### 5. Corporate proxy only: CA certificates

If your network intercepts TLS (for example Zscaler), copy the proxy root CA in PEM format to `infra/jenkins/extra-ca-certs/<name>.crt`. Git ignores these files. Without a proxy, leave the folder empty. On macOS with Zscaler:

```bash
security find-certificate -c "Zscaler Root CA" -p /Library/Keychains/System.keychain > extra-ca-certs/zscaler-root-ca.crt
```

### 6. Start Jenkins

```bash
cd infra/jenkins
docker compose up -d --build
```

This also starts the Pact Broker on `http://localhost:9292` (log in with `PACT_BROKER_USERNAME` and `PACT_BROKER_PASSWORD`). Open `http://localhost:8080` and log in with `JENKINS_ADMIN_ID` and `JENKINS_ADMIN_PASSWORD`. The jobs `lms-books-ci` and `lms-authnusers-ci` find the branches within 2 minutes. More detail: [`docs/odsoft/ci/README.md`](docs/odsoft/ci/README.md).

### 7. Verify the setup

Check both tokens with a temporary Docker configuration. The token goes through standard input, so it is not in the shell history or the process list:

```bash
cd infra/jenkins
export DOCKER_CONFIG="$(mktemp -d)"
grep '^GHCR_PUSH_TOKEN=' .env | cut -d= -f2- | docker login ghcr.io -u "$(grep '^GHCR_PUSH_USER=' .env | cut -d= -f2-)" --password-stdin
grep '^GHCR_PULL_TOKEN=' .env | cut -d= -f2- | docker login ghcr.io -u "$(grep '^GHCR_PULL_USER=' .env | cut -d= -f2-)" --password-stdin
docker logout ghcr.io
rm -rf "$DOCKER_CONFIG"
unset DOCKER_CONFIG
```

Both commands must print `Login Succeeded`.

Then start a first pipeline run: open `lms-books-ci → main` and click **Build Now**. The stages `Image publish` and `Image verify` must pass. The build description shows `<image>@sha256:<digest>`. The package appears in GHCR with the commit tag and `main`. The registry evidence and policies are in [`docs/odsoft/registry/README.md`](docs/odsoft/registry/README.md).
