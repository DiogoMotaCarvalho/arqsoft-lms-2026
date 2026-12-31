# Versioned container image (rubric 1.5)

Issue: #63 (part A of #51). Registry publication is #64: `../registry/README.md`.

Each service pipeline builds one image per commit, scans it, and starts it before the pipeline is green.

```mermaid
flowchart LR
  M[Mutation tests] --> P[Package<br/>tested JAR]
  P --> B[Image build<br/>tag = commit]
  B --> S[Image scan<br/>gate: fixable CRITICAL]
  S --> R[Image run check<br/>HEALTHCHECK = healthy]
```

## Evidence

| Run | Result | Folder |
|---|---|---|
| lms-books `main` #11, commit `245d10d8` | Success. Image `sha256:42eb109d93eb…`, health `healthy`. | `lms-books/raw/jenkins/main-245d10d8-build11/` |
| lms-authnusers `main` #14, commit `245d10d8` | Success. Image `sha256:178195bf685a…`, health `healthy`. | `lms-authnusers/raw/jenkins/main-245d10d8-build14/` |
| lms-books `demo/ci-fail-image-scan` #3, commit `74304f51` | **Controlled failure.** The scan gate finds 2 fixable CRITICAL CVEs (`libexpat` CVE-2024-45491, CVE-2024-45492) and stops the pipeline. The run check does not run. | `lms-books/raw/jenkins/demo-ci-fail-image-scan-74304f51-build3/` |

Each folder has:

| File | Content |
|---|---|
| `console.txt` | Full Jenkins log, including the `docker build` log. |
| `inspect.json` | `docker image inspect`: tag, image ID, size, user, labels, layers. |
| `trivy.json`, `trivy.txt` | Full Trivy report (all severities, vulnerabilities and secrets). |
| `health.json`, `run-check.log` | Docker health-check results and application log of the run check. |

The demo patch is `../ci/demo/ci-fail-image-scan.patch`. It changes only the `BASE_IMAGE` default of `lms-books` to an old Temurin Alpine image.

## Traceability

| Link | How |
|---|---|
| Image → commit | The tag is the full commit SHA. The label `org.opencontainers.image.revision` is the same SHA. The pipeline fails if the label does not match `GIT_COMMIT`. |
| Build → image | The Jenkins build description shows the commit and the image ID. |
| Image → tested JAR | The image copies the JAR that the same build compiled and tested. The `Package` stage only packages it (`-DskipTests`, tests already ran). |
| Commit → build info | `release.commit` is written to `build-info.properties` in the JAR. |

The image ID is the local image ID. The registry digest is recorded by the publish stage of #64 (`../registry/README.md`).

## Dockerfile decisions

| Topic | Decision | Reason |
|---|---|---|
| Base image | `eclipse-temurin:21-jre-alpine`, pinned by digest | Smallest official Temurin JRE with a shell (the health check needs `wget`). The digest pin makes a rebuild of the same commit use the same base. |
| Build of the JAR | Copy the CI JAR, no Maven stage in the Dockerfile | The tested artifact is the shipped artifact. A multi-stage Maven build would compile a second time and could ship code that the tests did not see. |
| Layers | Spring Boot `jarmode=tools extract --layers --launcher` in a first stage | Dependencies (97.6 MB) are one layer. A code change only changes the application layer (0.9 MB), so rebuilds and pulls reuse the big layer. |
| User | `app` (non-root, created in the image) | A compromised process cannot change the image file system as root. |
| Health | `HEALTHCHECK` on `/actuator/health` | The same check serves the CI run check, Compose and Swarm (rubric 3.7). |
| Build context | `.dockerignore` keeps only `target/*.jar` | Small context. Sources, `.env` files and reports cannot enter the image by accident. |
| Labels | OCI `title`, `source`, `revision`, `created` | Traceability without access to Jenkins. |

### Base image comparison

Sizes from `docker image inspect` on this host. Findings from Trivy 0.77.0, base image only, all severities.

| Base image | Size | CRITICAL | HIGH | MEDIUM | LOW | Shell |
|---|---|---|---|---|---|---|
| `eclipse-temurin:21-jre` (old Dockerfile) | 113.5 MB | 0 | 11 | 217 | 12 | yes |
| **`eclipse-temurin:21-jre-alpine` (chosen)** | **76.3 MB** | **0** | 19 | 22 | 13 | yes |
| `gcr.io/distroless/java21-debian12` | 62.2 MB | 2 | 18 | 75 | 30 + 3 unknown | no |

Distroless is the smallest. But today it has 2 CRITICAL findings, and it has no shell for the `HEALTHCHECK` or for debugging. A custom `jlink` runtime was **not measured**. It would remove unused JDK modules, but we would have to keep the module list and the base patches up to date ourselves.

### Before and after (lms-books)

| | Old Dockerfile, Boot 3.2.5 | New Dockerfile, Boot 4.2.1 |
|---|---|---|
| Image size (`inspect .Size`) | 183.9 MB | 165.1 MB |
| User | root | `app` |
| OS findings | 255 (0 CRITICAL) | 54 (0 CRITICAL) |
| Library findings | 184 (17 CRITICAL, 15 fixable) | 4 (0 CRITICAL) |
| Commit label | none | yes |

With the old Dockerfile and Boot 3.2.5, the new Dockerfile alone gave 146.6 MB. Boot 4 adds about 18 MB of dependencies.

## Scan gate

| Rule | Value |
|---|---|
| Blocks | Vulnerabilities with severity CRITICAL **and** a fixed version (`--severity CRITICAL --ignore-unfixed --exit-code 1`). |
| Reports only | All other vulnerabilities and secrets, in `trivy.json` / `trivy.txt`. |
| Exceptions | `.trivyignore` next to each Dockerfile. It is empty now. Each entry must have a reason, an owner and a review date. |
| Tool | Trivy 0.77.0, in the Jenkins image. A Jenkins lock (`trivy-cache`) runs one scan at a time. |

Why fixable CRITICAL only: a team can act on these at once (update the base or the library). Unfixed findings and HIGH findings would block every build with no action available.

The first scan of the upgraded code found 15 fixable CRITICAL findings in Spring Boot 3.2.5 libraries (Tomcat, spring-webmvc, spring-webflux, spring-security-web, netty). Spring Framework fixes exist only in 7.0.9+. So both services moved to **Spring Boot 4.2.1** (commit `d201a1e`). All 64 + 39 existing tests, the static-analysis counts and the PIT scores stayed the same.

### Known findings (not blocking)

| Finding | Severity | Action |
|---|---|---|
| `rsa.private.key` in `/app/BOOT-INF/classes` (secret scanner, rule `private-key`) | HIGH | **Real risk.** Anyone who can pull the image can sign JWTs. The key must leave the JAR and come in at runtime as a secret. This belongs to the secrets work of rubric 2.1 (issue #52). |
| 19 HIGH OS findings in Alpine 3.24 packages | HIGH | Fixed in newer Alpine packages. They go away when the pinned base digest is updated. |
| 2 HIGH library findings | HIGH | Wait for the next Boot 4.2.x patch. |

## Run check

The pipeline starts the image with `image-check.env` and waits up to 150 s for Docker health `healthy`. It always removes the container.

This differs from the spec, which said "poll `/actuator/health` on a random free port". The image `HEALTHCHECK` calls the same endpoint from inside the container. We chose it because the Jenkins container cannot reach a published host port on `localhost`, and because Compose and Swarm will use the same check later.

`image-check.env` gives only the configuration that the image does not contain on purpose: Swagger paths, an upload folder, and RabbitMQ listeners and health off. The database is the embedded H2. So the check proves that the image starts and answers. It does not test RabbitMQ or PostgreSQL. The smoke tests in dev and staging do that (rubric 3.6).

The run check found a real defect that the Spring tests did not: under Tomcat, `lms-authnusers` failed at startup on Boot 4 because `UserRepoCustomImpl` asked for an `EntityManager` bean too early. The security filter needs `UserRepository` while Tomcat starts, before JPA. The books repositories are not in that chain, so they keep plain `EntityManager` injection. The fix builds the shared `EntityManager` from the `EntityManagerFactory`.

## Jenkins and Docker

Jenkins uses the Docker daemon of the host through `/var/run/docker.sock` (`infra/jenkins/docker-compose.yml`). The Jenkins image adds the Docker CLI, buildx and Trivy, all pinned by digest.

| Option | Isolation | Speed | Setup | Decision |
|---|---|---|---|---|
| **Host socket** | None: access to the socket is root on the host. | Fast, shares the image cache. | One mount and one group. | Chosen for a local, single-user CI. |
| Docker-in-Docker sidecar | Better: own daemon. | Slower: empty cache per daemon. Needs `--privileged`. | Sidecar, TLS certs. | Alternative for a shared CI. |
| Kaniko / Buildah | Best: no daemon. | Medium. | Hard outside Kubernetes. Cannot `docker run` the run check. | Not chosen. |

`DOCKER_GID` in `infra/jenkins/.env` sets the group of the socket. The default `0` works on Docker Desktop. On Linux, use the `docker` group ID.

Trivy runs inside the Jenkins container, not as a sibling container. A sibling container cannot see the Jenkins workspace (it is in a named volume) and does not trust the proxy CA. The Jenkins image already trusts it (`extra-ca-certs`).

## Quality-gate reset

The Boot 4 commit added imports to `SpringDataUserRepository.java`. Ten old Checkstyle issues moved 1 or 2 lines. Warnings NG counted them as 10 new and 10 fixed, with the total unchanged at 165 (`lms-authnusers` `main` #9 to #11). We used the **Reset quality gate** command on #11, the same procedure as in `../ci/README.md`. Build #12 logs `Resetting reference build, ignoring quality gate result for one build`.

## Critical evaluation

| Decision | Benefit shown | Cost or residual risk | Revisit when |
|---|---|---|---|
| Copy the CI JAR into the image | The shipped artifact is the tested artifact | The image cannot be built without the CI build | Builds outside Jenkins become necessary |
| Alpine JRE pinned by digest | 76.3 MB, 0 CRITICAL in the base (§Base image comparison) | A pinned digest does not receive security fixes; 19 HIGH OS findings wait for a manual digest update | A new HIGH or CRITICAL fixable finding appears in the base; a scheduled base update job is the proposed improvement (not implemented) |
| Gate on fixable CRITICAL only | Every block is actionable; the gate stopped the old base (`demo/ci-fail-image-scan`) and led to Spring Boot 4.2.1 (`d201a1e`) | HIGH findings and secrets do not block; the JWT private key in the JAR is reported but shipped (§Known findings) | The key leaves `src/main/resources`; then add the secret scanner to the blocking rules |
| Run check with embedded H2 | It found a real start-up defect of lms-authnusers on Boot 4 (§Run check) | It does not test PostgreSQL or RabbitMQ; the smoke tests cover them later | A defect passes the run check and fails only in dev |
| Host Docker socket for builds | Fast builds with a shared cache | Root access to the host for the Jenkins container (§Jenkins and Docker) | The CI is shared with other users; Docker-in-Docker is then the next option |

The image decisions are adequate for a single-user CI on one laptop. The two risks that matter outside this setting are the shipped JWT private key and the socket access; both are documented, and neither is solved by this stage.
