# Continuous delivery of lms-books and lms-authnusers

Rubric items: ODSOFT 3.1 (automatic deploy to prod), 3.2 (notification and approval gate), 3.6 (smoke tests).

## Flow

Both pipelines (`services/lms-books/Jenkinsfile`, `services/lms-authnusers/Jenkinsfile`) continue after `Record deployment` on `main` only. On other branches every stage below is skipped, so a branch build ends after CI.

```mermaid
flowchart LR
  CI[CI stages<br/>... Image verify,<br/>Record deployment] --> L1
  subgraph L1 [lock stand-in-host]
    DD[Deploy dev] --> SD[Smoke dev] --> DS[Deploy staging] --> SS[Smoke staging]
  end
  SS -- "PROMOTION=auto<br/>(lms-books)" --> L2
  SS -- "PROMOTION=approval<br/>(lms-authnusers)" --> N[Notify<br/>email via Mailpit] --> A{Approval<br/>input, submitter<br/>RELEASE_APPROVERS}
  A -- approve --> L2
  A -- "reject / timeout" --> X[ABORTED<br/>prod unchanged]
  subgraph L2 [lock stand-in-host]
    DP[Deploy prod] --> SP[Smoke prod --read-only<br/>+ digest check]
  end
  SD -- fail --> F[FAILURE<br/>later stages skipped]
  SS -- fail --> F
```

| Stage | Command | Stops the pipeline when |
|---|---|---|
| Deploy dev / staging / prod | `DEPLOY_SERVICE=$SERVICE_NAME infra/ci/deploy.sh <env> $GIT_COMMIT` with `DOCKER_HOST=ssh://deploy@lms-remote` | the commit tag is missing, a secret is missing, instances do not converge, the running digest differs from the resolved digest, or `/actuator/health` is not `UP` |
| Smoke dev / staging | `infra/ci/smoke.sh <env> $SERVICE_NAME` | any check fails (non-zero exit) |
| Notify (B only) | `emailext` to the requestor and the commit authors | – |
| Approval (B only) | `input submitter: env.RELEASE_APPROVERS` inside `timeout(APPROVAL_TIMEOUT_MINUTES)` | rejected or timed out: build `ABORTED` |
| Smoke prod | `smoke.sh prod $SERVICE_NAME --read-only`, then `infra/ci/digest-check.sh prod $SERVICE_NAME target/image/published.txt` | a check fails, or the service spec or a running task does not use the published digest |

The three Jenkinsfile helpers `deployTo`, `smokeTest` and `remoteDocker` hold the shared logic. `remoteDocker` installs the SSH configuration from the credentials `remote-ssh` and `remote-known-hosts` (`infra/remote/ssh-setup.sh`) and logs in to GHCR with `ghcr-pull` in a temporary `DOCKER_CONFIG`, because the images are private and `docker stack deploy --with-registry-auth` forwards the client login to the Swarm.

## Service A and service B

| | Service A: lms-books | Service B: lms-authnusers |
|---|---|---|
| `PROMOTION` (Jenkinsfile environment) | `auto` | `approval` |
| Path to prod | staging smoke passes → prod | staging smoke passes → email → approval → prod |
| Reason | A defect in the catalogue affects reads of books only. | A defect in authentication blocks every user of every service, because all services accept only tokens that lms-authnusers issues. A person checks staging first. |

One parameter selects the path; both Jenkinsfiles contain the same stages, and `when { environment name: 'PROMOTION', value: 'approval' }` skips `Notify` and `Approval` for A.

## Which service has the approval gate

The two sources of the assignment place the gate differently.

| Source | Text | Gate on |
|---|---|---|
| ODSOFT project statement, §1.4.2 (functional requirements) | "For service A, the user triggering the pipeline must receive an email (or other type of notification) with the link to the deployed service (not the one in production) for accepting or rejecting promotion to the next environment." | service A |
| ODSOFT evaluation grid, 3.1 | "Automatic deployment of service A to production": "Pipeline promotion without manual deployment steps, image version and post-deployment checks in production." | none (A automatic) |
| ODSOFT evaluation grid, 3.2 | "Service B deployment after notification and manual approval": "Notification, approval gate, blocked execution before approval and traceable decision before deployment." | service B |

The two readings cannot both hold for one service: one service cannot be promoted to production with no manual step (grid 3.1) and also wait for an accept or reject decision (statement §1.4.2). The statement does not say which application is service A; the letters are labels only.

### Decision

The implementation follows the grid. Service A is lms-books, with automatic promotion (`PROMOTION = 'auto'` in `services/lms-books/Jenkinsfile`). Service B is lms-authnusers, with notification and approval (`PROMOTION = 'approval'` in `services/lms-authnusers/Jenkinsfile`).

Reasons:

1. The grid is the instrument of assessment. It names both behaviours and gives each a separate subcriterion (3.1, weight 10; 3.2, weight 25). Following the statement literally would leave one of the two subcriteria without a service that shows it.
2. The gate is placed on the service where a defect has the larger effect. lms-authnusers issues the tokens that every other service accepts, so a defective release blocks all users of all services. A defect in lms-books affects the catalogue only (table above). A manual check of staging before production is therefore of most value on lms-authnusers.
3. The assignment of the letters is free. After the grid fixes "A automatic, B gated", the safety argument decides which application receives which letter.

### Coverage of both readings

The approval mechanism does not depend on the service. Both Jenkinsfiles contain the same `Notify` and `Approval` stages, and only the value of `PROMOTION` selects the path. A change of that one value on lms-books would put the gate on lms-books; no new stage is necessary.

| Requirement of the statement (§1.4.2) | Evidence (service B run) |
|---|---|
| The user who triggers the pipeline receives an email | `emailext` to `requestor()`; lms-authnusers #50 email to `admin@lms.local`, the user that started the build: `raw/pipeline/authnusers-50-approval-email.eml` |
| The email contains the link to the deployed service, not the production one | The email gives the staging URL `http://localhost:9082/actuator/health`: `raw/pipeline/authnusers-50-approval-email.eml` |
| Accept promotion to the next environment | lms-authnusers #50, `Approved by Release approver`, prod deployed: `raw/pipeline/authnusers-50-approve.txt` |
| Reject promotion | lms-authnusers #54, `Rejected by Release approver`, prod unchanged: `raw/pipeline/authnusers-54-reject.txt`, `authnusers-54-reject-prod.txt` |

| Requirement of the grid | Evidence |
|---|---|
| 3.1: A promoted to prod with no manual step | lms-books #58, started by branch indexing, `Approval` skipped, digest check passes: `raw/pipeline/books-58-auto-prod.txt` |
| 3.2: notification, blocked execution, traceable decision | lms-authnusers #50 (approve), #54 (reject and refused non-approver), #58 (timeout): `raw/pipeline/` |

The behaviour that the statement requires is therefore implemented and shown. Under the literal reading of the statement, the only difference is the name of the service that carries the gate.

### Limitation

Under the literal reading, the statement requirement for service A is not met as written: lms-books, which is service A in this project, has no approval step. This is a deliberate choice in favour of the grid, and it is recorded here so that the difference is visible. The revisit condition is a clarification that the statement, not the grid, defines the expected assignment; the change is then the swap of the two `PROMOTION` values and one new evidence run per service.

## Deploy of one service

Each pipeline publishes only its own image for a commit. `deploy.sh` therefore reads `DEPLOY_SERVICE`. The named service is resolved to the digest of its commit tag. The other application service keeps the image that it runs in that stack. When the stack does not run it yet, the script uses its `main` tag in dev and staging and its `prod` tag in prod (see `docs/odsoft/health-rollback/README.md`). Without `DEPLOY_SERVICE`, the script deploys both services at one commit, as before (`infra/stack/deploy-test.sh` is unchanged). Evidence: `raw/local/deploy-one-service.txt`.

## Smoke tests

`infra/ci/smoke.sh <env> <service> [--read-only]` reads the ports from `infra/stack/env/<env>.env` and calls `http://$DEPLOY_HOST:<port>`.

| Service | Checks |
|---|---|
| lms-books | `GET /actuator/health` = `UP`; `POST /api/public/login` on lms-authnusers of the same environment with the seeded librarian `maria@gmail.com` (200 and a token); `GET /api/books/9789720706386` with that token (200 and the seeded ISBN) |
| lms-authnusers | `GET /actuator/health` = `UP`; the same login (200, token, user name in the body) |

The seeded data come from the `bootstrap` profile (`UserBootstrapper`, `Bootstrapper`), which `infra/stack/lms.yml` activates in every environment. Every request in the script changes no state: `AuthApi.login` authenticates and signs a token, and writes nothing. For this reason `--read-only` runs the same checks in prod. The script exits non-zero at the first failed check; `sh` then fails the stage and Jenkins skips the later stages.

The prod digest check compares three values: the published reference in `target/image/published.txt` (written by `Image publish`), the image in the service spec, and the image of every running task.

## Notification

`infra/jenkins/docker-compose.yml` adds the container `lms-p2-mailpit` (`axllent/mailpit:v1.27`) to the network `lms-ci`. Jenkins sends SMTP to `mailpit:1025` (Mailer and Email Extension, both in `infra/jenkins/casc.yaml`). The inbox is at `http://127.0.0.1:8025`; the port is bound to the loopback interface only.

Recipients: `requestor()` (the user who started the build) and `developers()` (the authors of the commits in the build). Jenkins users have the addresses in `casc.yaml`; commit authors use their Git address. The body contains the published image, the staging health URL (`http://$ENVIRONMENT_PUBLIC_HOST:<staging USERS_PORT>/actuator/health`), the approval link `${BUILD_URL}input/`, the build link, and the timeout. Example: `raw/rehearsal/build-3-approval-email.eml`.

## Approval gate

| Element | Configuration |
|---|---|
| Users | `approver` and `developer` in the Jenkins user database (`casc.yaml`). Passwords: `JENKINS_APPROVER_PASSWORD`, `JENKINS_DEVELOPER_PASSWORD` in the git-ignored `infra/jenkins/.env`. |
| Group `release-approvers` | The global variable `RELEASE_APPROVERS` (`approver`). The Jenkins user database has no groups, so the group is the comma-separated user list that `input` accepts as `submitter`. |
| Authorization | `globalMatrix`: admin has `Overall/Administer`; `approver` has `Overall/Read`, `Job/Read`, `Job/Build`, `Job/Cancel`; `developer` has the same without `Job/Cancel`. Anonymous users have no access. |
| Timeout | Parameter `APPROVAL_TIMEOUT_MINUTES`, default 30; the evidence runs use 2. The build timeout is 90 minutes so that CI plus the wait fits. |
| Lock | The approval waits outside `lock('stand-in-host')`. A pending approval does not block other deploys or campaigns. |

| Outcome | Behaviour | Log line |
|---|---|---|
| Approve | `Deploy prod`, `Smoke prod` run. | `Approved by Release approver`, `Prod deploy of <sha> approved by approver` |
| Reject | Build `ABORTED`; prod stages do not run. | `Rejected by Release approver` |
| Timeout | Build `ABORTED`; prod stages do not run. | `Cancelling nested steps due to timeout`, `Timeout has been exceeded` |
| User outside `RELEASE_APPROVERS` | Approve and abort refused; the build keeps waiting. | HTTP 400 `You need to be approver to submit this.` |

`Job/Cancel` was removed from `developer` because the input step also lets any user with `Job/Cancel` abort the input (`You need to be 'approver' (or have Job/Cancel permissions) to cancel this.`). Before the change, build 2 of the rehearsal was aborted by `developer`.

Bypass: a Jenkins administrator can always answer an input and can replay or edit a pipeline. The only administrator is the CI owner account; the gate therefore protects against other users, not against the administrator.

## Concurrency

`disableConcurrentBuilds()` serializes builds of one branch. `lock('stand-in-host')` (Lockable Resources) surrounds `Deploy dev` to `Smoke staging` and `Deploy prod` to `Smoke prod` in both pipelines, so a build of lms-books and a build of lms-authnusers never deploy at the same time. Load and failure campaigns take the same lock.

## Controlled failure

`docs/odsoft/ci/demo/ci-fail-smoke.patch` changes the default smoke ISBN to `9789720706387`, which the seeded data do not contain. The lms-books book request returns 404, so `Smoke dev` fails, and staging and prod are not deployed. The lms-authnusers smoke test does not request a book and still passes, so the same commit can serve as a normal lms-authnusers run. The rehearsal (build 7) used an earlier variant of the patch that changed the password and failed both services.

The patch ran on `main` as commit `0e612b0`; commit `be0e086` reverted it. Each commit tag can be published only once (`image-publish.sh` refuses to overwrite it), so every pipeline run that reaches the image stages needs a new commit.

## Evidence

### Rehearsal (complete)

The job `delivery-rehearsal` runs the delivery stages of `services/lms-authnusers/Jenkinsfile` at commit `5e20a7f` in the real Jenkins, against the stand-in host. The script is `raw/rehearsal/delivery-rehearsal.groovy`: the stages and helpers are copied unchanged; only `branch 'main'` is replaced by `expression { true }` and `GIT_COMMIT` is fixed to `51364979dd811f5b271c0ebece13f56941b66b2e` (images `lms-authnusers@sha256:cde31e4c…`, `lms-books@sha256:3578fd98…`). The workspace holds a copy of `infra/` without keys or secrets files. Build 3 ran before the email wording change of `5e20a7f`; builds 4, 5 and 7 ran with `5e20a7f`. Build 6 was a second timeout run with an ineffective patch and is not used.

| Check | Result | File |
|---|---|---|
| Deploy and smoke dev and staging over SSH | Digests match; smoke tests pass. | `raw/rehearsal/build-3-approve.txt` |
| Email | Sent to `developer@lms.local` (the requestor), with image, staging URL and approval link. | `raw/rehearsal/build-3-approval-email.eml` |
| Non-approver refused | `developer`: approve 400, abort 400, stop 403. | `raw/rehearsal/build-3-non-approver.txt` |
| Approve | `approver` approved; prod deployed; read-only smoke and digest check pass; `SUCCESS`. | `raw/rehearsal/build-3-approve.txt` |
| Reject | `Rejected by Release approver`, `ABORTED`; prod service versions identical before and after. | `raw/rehearsal/build-4-reject.txt`, `build-4-reject-prod.txt` |
| Timeout (2 min) | `Timeout has been exceeded`, `ABORTED`; prod service versions identical. | `raw/rehearsal/build-5-timeout.txt`, `build-5-timeout-prod.txt` |
| Smoke failure in dev | Login 401, `Smoke dev` fails, `FAILURE`; staging and prod service versions identical. | `raw/rehearsal/build-7-smoke-failure.txt`, `build-7-smoke-failure-state.txt` |
| Scripts on the dev stack | smoke pass, wrong ISBN fails (404), unknown service fails, digest match and mismatch. | `raw/local/smoke-dev.txt` |

### Multibranch runs on `main`

Jenkins was rebuilt from the main checkout at `feb26c2` (which contains the merge `da1a7d3`). The builds were started by the admin user with `APPROVAL_TIMEOUT_MINUTES=2` for lms-authnusers. Files are in `raw/pipeline/`.

| Check | Build | Commit | Result | Files |
|---|---|---|---|---|
| B: approve | lms-authnusers-ci/main #50 | `feb26c2` | Email to the requestor `admin@lms.local`. `Approved by Release approver`. Prod deployed; read-only smoke passes; digest check: published, service and tasks all `lms-authnusers@sha256:794b80df…`. `SUCCESS`. | `authnusers-50-approve.txt`, `authnusers-50-approval-email.eml`, `authnusers-50-approve-prod.txt` |
| B: user outside `RELEASE_APPROVERS` | lms-authnusers-ci/main #54 | `0e612b0` | `developer`: approve 400 `You need to be approver to submit this.`, abort 400, stop 403; the build keeps waiting. | `authnusers-54-non-approver.txt` |
| B: reject | lms-authnusers-ci/main #54 | `0e612b0` | `approver` aborts the input: `Rejected by Release approver`, `ABORTED`. Prod service versions identical before and after. | `authnusers-54-reject.txt`, `authnusers-54-reject-prod.txt` |
| Smoke failure in dev (A) | lms-books-ci/main #54 | `0e612b0` | `FAIL: GET http://lms-remote:10081/api/books/9789720706387 returned 404`; `Deploy staging` and later stages skipped; `FAILURE`. Staging and prod service versions identical before and after. | `books-54-smoke-failure.txt`, `books-54-smoke-failure-state.txt` |
| A: full run to prod | lms-books-ci/main #58 | `860f175` | Started by branch indexing, no manual step. Dev, staging and prod deployed; all smoke tests pass; `Approval` skipped by its `when` condition; digest check `PASS: lms-prod_lms-books runs the published digest` (`lms-books@sha256:6ca70024…`). `SUCCESS`. | `books-58-auto-prod.txt`, `books-58-auto-prod-state.txt` |
| A: earlier attempt | lms-books-ci/main #57 | `30af662` | `Image verify` failed: the GHCR login returned `reading HTTP CONNECT: unexpected EOF`. Commit `860f175` added a three-attempt retry to that login. | `books-57-ghcr-login-eof.txt` |
| B: timeout | lms-authnusers-ci/main #58 | `30af662` | No answer for 2 minutes: `Cancelling nested steps due to timeout`, prod stages skipped, `ABORTED`. Prod service versions identical before and after. | `authnusers-58-timeout.txt`, `authnusers-58-timeout-prod.txt` |

Failed attempts, kept as evidence of the cause:

- lms-books #50 and lms-authnusers #49 (`feb26c2`) were stopped by the Jenkins restart.
- lms-books #51 (`feb26c2`): `Image verify` failed with `reading HTTP CONNECT: unexpected EOF` on `ghcr.io`. The commit tag was already published, so lms-books #52 on the same commit could not publish again.
- lms-authnusers #51 (`feb26c2`): `Commit tag … already points to sha256:794b80df…. Refusing to overwrite it`. lms-authnusers #53 (`0e612b0`): `docker login ghcr.io` timed out.
- lms-books #56 and lms-authnusers #56 (`be0e086`): the GHCR login before `Deploy staging` and `Deploy dev` timed out (`Client.Timeout exceeded while awaiting headers`). Files: `books-56-ghcr-login-timeout.txt`, `authnusers-56-ghcr-login-timeout.txt`. Both commit tags are now published, so these commits cannot run again.

- lms-books #57 (`30af662`, started by branch indexing): `Image verify` failed on the GHCR login (`unexpected EOF`). The lms-authnusers build #57 of the same indexing was aborted before `Image publish`, so that #58 could run on the same commit with `APPROVAL_TIMEOUT_MINUTES=2`.

Known limitation, seen in lms-books #58: lms-prod did not exist before the run, so `deploy.sh` started lms-authnusers in prod from its `main` tag (`lms-authnusers@sha256:da2e51de…`). The `main` tag moves at `Image publish`, before the approval, so this image had not been approved (lms-authnusers #58 timed out). The gap exists only when the stack of the other service is missing; when it runs, `deploy.sh` keeps its running image. lms-prod was removed after the run.

The GHCR connection goes through the Docker Desktop proxy of the host machine and failed intermittently. Commit `d20597c` retries the deploy login three times; the login in `Image verify` (CI, #52) has no retry. The A full run needs one new commit on `main` that touches `services/lms-books/`. The full path of A up to staging and the prod stages with the digest check are shown by the B approve run (#50), which uses the same helpers.
