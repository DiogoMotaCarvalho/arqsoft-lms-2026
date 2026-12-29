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

## Deploy of one service

Each pipeline publishes only its own image for a commit. `deploy.sh` therefore reads `DEPLOY_SERVICE`. The named service is resolved to the digest of its commit tag. The other application service keeps the image that it runs in that stack. When the stack does not run it yet, the script uses its `main` tag. Without `DEPLOY_SERVICE`, the script deploys both services at one commit, as before (`infra/stack/deploy-test.sh` is unchanged). Evidence: `raw/local/deploy-one-service.txt`.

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

`docs/odsoft/ci/demo/ci-fail-smoke.patch` changes the default smoke password. Login returns 401, so `Smoke dev` fails for both services, and staging and prod are not deployed. To run it on a pipeline: apply the patch on `main`, start the build, and revert the commit after the run.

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

### Multibranch runs on `main` (pending)

These runs need the commits on `origin/main`, because the multibranch jobs read the Jenkinsfile from Git. Results go to `raw/pipeline/`.

1. `lms-books-ci` on `main`: full run to prod with the digest check (A).
2. `lms-authnusers-ci` on `main` with `APPROVAL_TIMEOUT_MINUTES=2`: approve, reject, timeout, and the `developer` attempt.
3. `lms-books-ci` with `ci-fail-smoke.patch` on `main`: dev smoke fails; staging and prod unchanged.
