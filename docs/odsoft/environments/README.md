# Environments as code (rubric 2.1)

Issue: #65 (part A of #52). Part B is #66: the stacks run on a **stand-in host** reached over SSH, see [`remote-host.md`](remote-host.md). Decision records: `docs/adr/0001-single-swarm-host-for-all-environments.md`, `docs/adr/0002-stand-in-host-instead-of-a-remote-host.md`.

Each **environment** (dev, staging, prod) is one Docker Swarm stack. All three stacks come from the same stack file. Only a small parameter file differs per environment. Part A runs on a local single-node Swarm (Docker Desktop). Part B runs the same files on the stand-in host.

```mermaid
flowchart LR
  subgraph S[lms-&lt;env&gt; stack]
    B[lms-books<br/>APP_REPLICAS instances] --- BD[(books-db)]
    U[lms-authnusers<br/>APP_REPLICAS instances] --- UD[(users-db)]
    B --- R[rabbitmq]
    U --- R
  end
  C[Client] -- "BOOKS_PORT" --> B
  C -- "USERS_PORT" --> U
```

## Files

| File | Content |
|---|---|
| `infra/stack/lms.yml` | The shared stack: services, networks, volumes, secrets, health checks, update policy. |
| `infra/stack/env/<env>.env` | Non-secret parameters of one environment. The environment name comes from the file name. |
| `infra/stack/secrets.env.example` | The names of the secret values. Copy it to `infra/stack/<name>.secrets.env` (git-ignored). |
| `infra/ci/stack-secrets.sh <env> [secrets-file]` | Creates the Swarm secrets of one environment. Without a file, it reads the values from the environment (for Jenkins credentials). Existing secrets are kept. |
| `infra/ci/deploy.sh <env> <commit-sha> [out-dir]` | Deploys one commit to one environment and verifies it. |
| `infra/stack/deploy-test.sh <commit-sha> <secrets-file> <out-dir>` | The test: controlled failures, recreate from nothing, instance counts, versions, endpoints, isolation. |

## Parameters

| Environment | Stack | Instances per application service | lms-books port | lms-authnusers port |
|---|---|---|---|---|
| dev | `lms-dev` | 1 | 10081 | 10082 |
| staging | `lms-staging` | 2 | 9081 | 9082 |
| prod | `lms-prod` | 2 | 8081 | 8082 |

`deploy.sh` sets `BOOKS_IMAGE` and `USERS_IMAGE` to `<image>@sha256:…`. A tag never reaches the stack.

## Services, networks and volumes

| Service | Instances | Networks | Volume | Published port |
|---|---|---|---|---|
| `lms-books` | `APP_REPLICAS` | `books-data`, `messaging` | `books-uploads` at `/tmp` (shared by all instances) | `BOOKS_PORT` |
| `lms-authnusers` | `APP_REPLICAS` | `users-data`, `messaging` | none | `USERS_PORT` |
| `books-db` (Postgres 16) | 1 | `books-data` | `books-db-data` | none |
| `users-db` (Postgres 16) | 1 | `users-data` | `users-db-data` | none |
| `rabbitmq` (3, management) | 1 | `messaging` | `rabbitmq-data` | none |

- **Database per service.** Each application service has its own Postgres on its own network. lms-authnusers cannot reach `books-db`.
- **One instance of each database and of RabbitMQ.** Two Postgres "replicas" without replication are two different databases. The old `services/lms-books/docker-compose-swarm.yml` did this. It is deleted.
- **Stack names isolate environments.** Swarm prefixes every network and volume with the stack name, for example `lms-prod_books-db-data`. `docker stack rm lms-staging` does not touch `lms-prod` (tested).
- **Shared uploads.** Both lms-books instances mount the same volume at `/tmp`. The JVM temp files go to `/home/app` (`JAVA_TOOL_OPTIONS`), so the instances share only the uploaded files. This works only on one node. A multi-node Swarm needs NFS or object storage. Evidence: `raw/prod-books-shared-uploads.txt`.
- **Health check.** Each application service is healthy when `/actuator/health` returns `UP`, which includes the database and RabbitMQ. Swarm marks a task `Running` only after the health check passes.
- **Update policy.** `order: start-first`, `parallelism: 1`: a new instance starts and becomes healthy before an old one stops. Rollback on a failed health check is rubric 3.7, not this issue.
- **Data.** `SPRING_JPA_HIBERNATE_DDL_AUTO=update` replaces the `create` of the `bootstrap` profile. Otherwise each new instance would drop the schema.

## Secrets

| Swarm secret (`lms-<env>-…`) | Used by | Mounted as |
|---|---|---|
| `books-db-password` | lms-books, books-db | `spring.datasource.password`, `db_password` |
| `users-db-password` | lms-authnusers, users-db | `spring.datasource.password`, `db_password` |
| `rabbitmq-password` | both application services | `spring.rabbitmq.password` |
| `rabbitmq-conf` | rabbitmq | `/etc/rabbitmq/conf.d/20-lms.conf` (`default_user`, `default_pass`) |
| `jwt-private-key`, `jwt-public-key` | both application services | `jwt-private.pem`, `jwt-public.pem` |

Why this design:

- **No value in git, in the stack file or in the container environment.** Swarm stores secrets encrypted in its Raft log and mounts them as in-memory files under `/run/secrets/`. The container environment holds only file paths (`raw/prod-books-env.txt`). A `grep` for the generated passwords in all evidence finds nothing.
- **No code change.** Spring reads `/run/secrets/` with `SPRING_CONFIG_IMPORT=configtree:/run/secrets/`. The file name is the property name. The JWT keys use `JWT_PRIVATE_KEY=file:/run/secrets/jwt-private.pem`. Postgres reads `POSTGRES_PASSWORD_FILE`.
- **Per-environment names.** Staging and prod can have different values, and removing one environment's secrets does not affect another.
- **Immutable.** A Swarm secret cannot change. `stack-secrets.sh` keeps an existing secret. To rotate, remove the stack and the secret, then create both again. A versioned rotation (`…-v2` names) is out of scope.
- **Known limit.** The JWT key pair is still also in the images, from `src/main/resources`. The stack overrides it, but the committed private key must be treated as public. Create a new key pair in `infra/stack/keys/` (git-ignored) with `openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out infra/stack/keys/jwt.private.key` (Spring needs PKCS#8, `BEGIN PRIVATE KEY`) and `openssl rsa -in infra/stack/keys/jwt.private.key -pubout -out infra/stack/keys/jwt.public.key`, and point the secrets file to it.

## Deploy script

```mermaid
flowchart TD
  H{Docker host answers<br/>on DOCKER_HOST?} -- no --> F0[Fail: Cannot reach the Docker host …]
  H -- yes --> A
  A[Read env/&lt;env&gt;.env] --> R{Commit tag in GHCR<br/>for both services?}
  R -- no --> F1[Fail: Commit tag … not found<br/>stack unchanged]
  R -- yes --> S{All secrets of the<br/>stack file exist?}
  S -- no --> F2[Fail: Missing secret lms-&lt;env&gt;-…<br/>stack unchanged]
  S -- yes --> D[docker stack deploy<br/>--with-registry-auth, image@digest]
  D --> W{All instances Running<br/>with the resolved image<br/>within 300 s?}
  W -- no --> F3[Fail + docker stack ps]
  W -- yes --> V[Compare running digest<br/>with resolved digest]
  V --> E[GET /actuator/health on both ports]
  E --> OK[deployed.txt]
```

- The digest is the SHA-256 of the raw manifest from GHCR, the same method as `infra/ci/image-publish.sh`. The lookup uses the same `retry` (`infra/ci/retry.sh`): 3 attempts, 10 s apart. A "not found" answer is final and is not retried.
- The script needs a `docker login ghcr.io` with the read-only `ghcr-pull` token. `--with-registry-auth` passes it to the Swarm nodes.
- `DOCKER_HOST` selects the Swarm (part B: `ssh://…`, see `remote-host.md`). `DEPLOY_HOST` selects the host for the endpoint check (default `localhost`, also in `deploy-test.sh`). `DEPLOY_TIMEOUT_SECONDS` changes the wait (default 300).

Run by hand:

```bash
cp infra/stack/secrets.env.example infra/stack/local.secrets.env   # edit the values
docker swarm init                                                   # once
infra/ci/stack-secrets.sh staging infra/stack/local.secrets.env
infra/ci/deploy.sh staging <commit-sha>
```

## Evidence

Commit `5136497…`, images `lms-books@sha256:3578fd98…` and `lms-authnusers@sha256:cde31e4c…`. Docker Desktop 27.4.0, single-node Swarm.

| Check | Result | File in `raw/` |
|---|---|---|
| Controlled failure: unknown commit `0000…` on staging | **Blocked.** `Commit tag 0000… not found`. The services of `lms-staging` are the same before and after. | `test-run/unknown-commit.txt` |
| Controlled failure: dev without secrets | **Blocked.** `Missing secret lms-dev-…`, one line per secret. Nothing deployed. | `test-run/missing-secret.txt` |
| Staging recreated from nothing (stack, volumes, secrets removed) | **Success.** 2/2 instances of each application service, running digests equal the resolved digests, every container has the revision label `5136497…`, both endpoints `UP`. | `test-run/staging-*.txt` |
| Dev recreated from nothing | **Success.** 1/1 instances, ports 10081/10082 `UP`. | `test-run/dev-*.txt` |
| Prod recreated from nothing | **Success.** 2/2 instances, ports 8081/8082 `UP`. | `test-run/prod-*.txt` |
| Staging removed while prod runs | **Prod stays healthy**, 2/2 instances, endpoints `UP`. | `test-run/deploy-test.txt` |
| New JWT key pair (`infra/stack/keys/`, not in git) | **Only the new key is trusted.** A login token from lms-authnusers gets `200` on lms-books. The same claims signed with the committed key get `401`. | `test-run/deploy-test.txt` |
| State after the run | Services, networks, volumes and secrets of dev and prod. | `service-ls.txt`, `network-ls.txt`, `volume-ls.txt`, `secret-ls.txt` |
| No secret in the environment | Only file paths. | `prod-books-env.txt`, `prod-books-secret-files.txt` |
| Shared uploads | A file written by one lms-books instance is read by the other. | `prod-books-shared-uploads.txt` |

In the first deploy, lms-books restarts a few times until its database accepts connections. Swarm restarts the task (`restart_policy: any`), and `deploy.sh` waits for convergence. The test checks the result, not the number of restarts.

The `deploy-test.sh` result checks do not reuse the digest logic of `deploy.sh`. They read the `org.opencontainers.image.revision` label from each running container and compare it with the commit.

## Critical evaluation

- **Reproducibility shown.** Staging, dev and prod were each removed and recreated from the versioned files only; the running digests matched the resolved digests and every container carried the commit label (§Evidence). The deploy script refuses an unknown commit and a missing secret without changing the stack.
- **Conditions of applicability.** The design assumes one Swarm per host (ADR 0001): every environment shares CPU and memory. Removing staging does not affect prod (§Evidence), but a load test in staging competes with prod for the same CPUs. The load and continuity campaigns therefore ran in staging with the threats to validity stated in `../continuity/README.md` §5.
- **Weak points.** Swarm secrets are immutable, and rotation means removing the stack (§Secrets). The JWT key pair is still inside the images (§Secrets, "Known limit"). `SPRING_JPA_HIBERNATE_DDL_AUTO: update` changes the schema at start, so a recreated environment is reproducible but a rollback does not restore the schema (`../health-rollback/README.md`, Trade-offs).
- **Revisit when** the environments move to separate hosts: the stack file and `deploy.sh` stay, and only `DOCKER_HOST` and `DEPLOY_HOST` change (`remote-host.md`). Versioned secret names (`…-v2`) and schema migrations with a versioned tool are the proposed improvements; neither is implemented.
