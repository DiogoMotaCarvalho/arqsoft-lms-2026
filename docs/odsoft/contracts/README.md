# Consumer-driven contracts gate delivery (ODSOFT P2, criterion 1.4)

Issue #50. The CI stages are described in [`../ci/README.md`](../ci/README.md). The image stages are in [`../image/README.md`](../image/README.md).

## Summary

| Requirement | Where |
|---|---|
| Consumer tests publish versioned contracts | `Contract tests` and `Publish pacts` stages. The version is the commit SHA. The branch is the Git branch. |
| Provider verification in the provider pipeline | `Provider verification` stage. It fetches the pacts from the broker and publishes the result. |
| An incompatible change blocks progression | Branch `demo/ci-fail-contract`, build #3. Verification fails, the pipeline stops, no image is built. `can-i-deploy` for that commit says no. |
| Version management is justified | [Version management](#version-management) below. |

## Scope

| Contract | Consumer | Provider | Why |
|---|---|---|---|
| Book created event (`a book created event`) | `lms-books-book-events-consumer` (the book event listener) | `lms-books-book-events-provider` (the book event publisher) | `lms-books` instances sync through these events. During a rollout, two instances can run different versions. |
| Book updated event (`a book updated event`) | same | same | same |

- The pacts are Pact V4 asynchronous message pacts. There are no HTTP pacts, because no service calls another service over HTTP.
- `lms-authnusers` has no events, so it has no pacts. Its pipeline has the same stages. They pass and report "nothing to check" (see below). When ARQSOFT #39 and #44 add events, the new tests are verified with no pipeline change.
- `can-i-deploy` for staging and prod, and the deployments there, are #53.

## Infrastructure

```mermaid
flowchart LR
  subgraph lms-ci["Docker network lms-ci (infra/jenkins/docker-compose.yml)"]
    J[Jenkins] -->|Maven pact:publish, provider verification| PB[Pact Broker 2.125.0]
    J -->|docker run pact-cli 1.5.0.5| CLI[pact-broker can-i-deploy / record-deployment]
    CLI --> PB
    PB --> DB[(Postgres 17.6)]
  end
```

| Item | Value |
|---|---|
| Broker image | `pactfoundation/pact-broker:3.3.1-pactbroker2.125.0` (pinned) |
| CLI image | `pactfoundation/pact-cli:1.5.0.5` (pinned, in `infra/ci/pact-broker.sh`) |
| URL from Jenkins | `http://pact-broker:9292` (JCasC global variable `PACT_BROKER_URL`) |
| URL from the host | `http://localhost:9292` |
| Credentials | `PACT_BROKER_*` in the gitignored `infra/jenkins/.env`. Jenkins gets the password as a Compose secret and exposes it as the credential `pact-broker`. Public read is off. The logs show the password as `****`. |

The old `services/lms-books/PactDockerCompose.yml` (image `latest`, user `admin/admin`) is deleted.

## Pipeline stages

They run after `Mutation tests` and before `Package`, in both services. A failure in any of them stops the pipeline.

| Stage | Command (from the service folder) | Fails when |
|---|---|---|
| Contract tests | `./mvnw -Ppact-tests test` | A consumer test fails. The `*CDCDefinitionTest` classes write `target/pacts/*.json`. |
| Publish pacts | `./mvnw pact:publish -Dpact.participant.version=$GIT_COMMIT -Dpact.participant.branch=$BRANCH_NAME` | The broker rejects the pact. Skipped with a message when `target/pacts` has no pact. |
| Provider verification | `./mvnw -Ppact-producer-tests verify -Dpact.verifier.publishResults=true ...` | The real payload from the publisher does not match a pact selected from the broker. The result is published in every case. |
| can-i-deploy | `infra/ci/pact-broker.sh can-i-deploy <svc> $GIT_COMMIT dev target/pact-broker` | The broker has no successful verification between this version and the versions in dev. |
| Record deployment (main only, after `Image verify`) | `infra/ci/pact-broker.sh record-deployment <svc> $GIT_COMMIT dev target/pact-broker` | The broker cannot record the deployment. |

`pact-broker.sh` finds the pacticipants of a service by the name prefix `<svc>-` in the broker. When there is none, it reports "nothing to check" and passes. We chose this over `--ignore`, because a new pacticipant that follows the naming rule is then checked automatically. It creates the `dev` environment the first time.

The provider test selects these consumer versions: `mainBranch`, `matchingBranch` and `deployedOrReleased`. A feature branch is so verified against its own consumer pacts, against `main`, and against what runs in `dev`.

## Version management

| Decision | Choice | Why |
|---|---|---|
| Pacticipant version | Full commit SHA | It is the image tag since #63, so one value links the contract, the verification result, the build and the image. The Maven version (`0.0.1-SNAPSHOT`) never changes, so the broker could not tell two builds apart. |
| Branch | `BRANCH_NAME` from Jenkins | The broker knows which pacts are on `main`. Feature branches do not replace them. The provider selects `mainBranch` and `matchingBranch`. |
| Environments | `record-deployment` to `dev` | `can-i-deploy --to-environment dev` compares with what is recorded there, not with the "latest" pact. In this issue, "deployed to dev" means "image published and verified on `main`". #53 adds staging and prod. |
| Tags | Not used | Branches and environments replace tags in Pact Broker 2.x. |
| Pacticipant names | `<service>-<contract>-consumer` and `<service>-<contract>-provider` | The matrix shows which service owns each side, and the prefix lets the script find them. The old names (`book_created-consumer`, `book_updated-consumer`, `book_event-producer`) are replaced. |

## Runs

Each run is stored in `<svc>/raw/jenkins/<branch>-<commit>-build<n>/`, with `console.txt` and `reports.zip`. Broker captures are in `lms-books/raw/broker/`.

### Success: `main` build #29 (`3d32c3a`)

| Service | Contract stages | Result |
|---|---|---|
| lms-books | Consumer: 2 tests pass, 1 pact published. Provider: 2 interactions verified, result published. `can-i-deploy`: `Computer says yes \o/`. Record deployment: both pacticipants recorded in `dev`. | Image built, scanned, published and verified. `SUCCESS`. |
| lms-authnusers | `No pacticipants named lms-authnusers-* in the broker: lms-authnusers has no contracts, nothing to can-i-deploy.` | `SUCCESS`. |

`matrix-after-main-build29.json` holds the matrix after this run. Each row is one consumer version against one provider version, with the branch and the result. It also shows `cc1f765` on branch `local-test`: a manual run against the broker before the pipeline changes.

### Controlled failure: `demo/ci-fail-contract` build #3 (`8cc9ea8`)

The patch is `../ci/demo/ci-fail-contract.patch`. It adds a `getTitle()` with `@JsonProperty("bookTitle")` to `BookViewAMQP`, so the publisher sends `bookTitle` instead of `title`. The consumer test does not change. The consumer still expects `title`.

| Stage | Result |
|---|---|
| Static analysis | 0 new issues. The change is placed at the end of the class, because an earlier try (build #2) moved an old Checkstyle issue and failed this gate instead. |
| Contract tests, Publish pacts | Pass. The pact is the same as on `main` (same pact version `fe9fbd7`). |
| Provider verification | `Actual map is missing the following keys: title` for both events. `Tests run: 2, Failures: 2`. The failed result is published to the broker. |
| can-i-deploy, Package, Image *, Record deployment | Skipped. No image is built or published. |

`can-i-deploy-demo-8cc9ea8d.txt` is the gate asked by hand for the same commit after the build: `Computer says no`, `SUCCESS? false`, exit code 1. If verification had not failed the stage, the gate would still have stopped the pipeline. `matrix-after-demo-build3.json` shows the failed row next to the green `main` rows.

To run it again on a newer `main`:

```bash
git switch -C demo/ci-fail-contract main
git apply docs/odsoft/ci/demo/ci-fail-contract.patch
git commit -am "Demo: rename title to bookTitle in the book event payload to break the book event contract"
git push -f -u origin demo/ci-fail-contract
```

## Limits

- In Jenkins, only one contract pair gates delivery, and both sides are in `lms-books`. The 17 cross-service pacts of ARQSOFT #44 are verified by `infra/contracts/arq-pacts.sh` and `./mvnw verify`, outside Jenkins (`docs/arqsoft/contracts.md` §6, `docs/arqsoft/traceability.md` gap G2).
- `dev` is not a running environment yet. The recorded deployment stands for the image that `main` published.
- The runs come from the local Jenkins and broker (`infra/jenkins/`), not the team Jenkins. See `../ci/README.md`.
- Two duplicate tests that read local pact files (`BooksCDCConsumerIT`, `BooksProducerCDCIT`) were removed. The consumer test and the broker-based provider test cover the same checks.

## Critical evaluation

- **What the gate proves.** A field renamed by the provider fails provider verification, the failed result is published, and no image is built (`demo/ci-fail-contract` #3). The by-hand `can-i-deploy` for the same commit also answers no, so the gate holds even if the verification stage were skipped.
- **Version management.** The pacticipant version is the commit SHA, which is also the image tag (§Version management). One value therefore links the contract, its verification and the deployed image. This works because each service has one pipeline per commit; a build that publishes two images from one commit would need a second identifier.
- **Weak points.** The only gated pair has both sides in one service, so the gate shows the mechanism, not independence between teams. `dev` stands for "published from `main`", not for a running environment (§Limits).
- **Conditions of applicability.** Consumer-driven contracts pay off when a consumer and a provider change at different times. With both sides in one service and one commit, a breaking change is caught equally by a unit test; the value here is the demonstration of the mechanism for the cross-service pacts.
- **Revisit when** a new service gets a pipeline: add its ARQSOFT pacticipants to the `can-i-deploy` selection of `infra/ci/pact-broker.sh` and use `record-deployment` per real environment. Not implemented.
