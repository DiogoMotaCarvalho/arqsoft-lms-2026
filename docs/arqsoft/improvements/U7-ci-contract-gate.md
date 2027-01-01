# U7 — CI contract gate for the ARQSOFT services (gap G2)

## Cause

The contract tactic of QS-COMPAT-01/02 (`docs/arqsoft/contracts.md`) was only run by hand with `infra/contracts/arq-pacts.sh`. A local probe on `1941116` confirmed the gap:

- `services/*/Jenkinsfile` existed only for `lms-books` and `lms-authnusers`; `lms-gateway`, `lms-lendings`, `lms-library-process` and `lms-readers` had no pipeline.
- The `jobs` section of `infra/jenkins/casc.yaml` created only `lms-books-ci`, `lms-authnusers-ci` and `load-campaign`.
- The ODSOFT pipelines select pacticipants by the prefix `<service>-` (`infra/ci/pact-broker.sh`), so they never check the ARQSOFT pacticipants (`contracts.md`, pacticipant names).
- `arq-pacts.sh` mounted the pact folders into the Pact CLI container with `-v "$DIR:/pacts"`. Inside the Jenkins container the workspace is in the named volume `jenkins_home`, which is not a path of the Docker host, so the script could not run in Jenkins. It also took the branch from `git rev-parse --abbrev-ref HEAD`, which is `HEAD` on a Jenkins checkout.

A breaking change could therefore merge without a failed build; the only block was the manual run in `docs/arqsoft/raw/44-contracts/2026-12-29-a9fa160-contract-break/`.

## Alternatives

| Option | Pros | Cons |
|---|---|---|
| A. One pipeline `infra/ci/arqsoft/Jenkinsfile`, job `arqsoft-ci`, reusing `arq-pacts.sh` (chosen) | The contracts are cross-service: one run verifies all consumers and providers at one commit, which is what `can-i-deploy` checks. One gate script for manual and CI use. No change to the ODSOFT pipelines. | Every build verifies all four services (longer builds); no per-service image or deployment stages. |
| B. One Jenkinsfile per new service, cloned from `services/lms-books/Jenkinsfile` | Same shape as ODSOFT; per-service triggers. | Four copies of ~480 lines; each pipeline sees only its own pacts, so a provider change is checked against the consumer version on the broker, not against the same commit; image/deploy stages are out of scope of G2. |
| C. Extend the prefix selection of `pact-broker.sh` to the ARQSOFT pacticipants | Small change. | Changes the gate of the existing ODSOFT jobs, which do not verify the ARQSOFT pacts, so they would block (`contracts.md`); out of the allowed files. |

Decision: A. QS-COMPAT-01 requires that a breaking change fails provider verification before deployment; QS-COMPAT-02 requires that an additive change passes. A single gate at one commit tests exactly this response, and the build result is the response measure (red = blocked, green = deployable).

## Change

| Commit | Change |
|---|---|
| `4f274dc` | `infra/contracts/arq-pacts.sh`: stream the pact files into the Pact CLI container with `tar` over stdin (works from the host and from Jenkins); `PACT_BRANCH` overrides the branch. |
| `976917c` | `infra/ci/arqsoft/Jenkinsfile`: stages `Verify` (`sh ./mvnw clean verify` for the four services, JUnit reports), `Contract gate` (`arq-pacts.sh`: local contract tests, publish, broker verification with published results, `can-i-deploy`), `Deployable`; archives `target/arqsoft-contracts/**`. `infra/jenkins/casc.yaml`: new multibranch job `arqsoft-ci`; existing jobs unchanged. |

`arq-pacts.sh` exits non-zero when any of `local`, `verification` or `can-i-deploy` fails, so the `Contract gate` stage fails and `Deployable` is skipped.

## Expected effect

- Pass: on `improve/p2` (or `main` after merge) the build is green; `run.txt` shows `local 0`, `verification 0`, `can-i-deploy 0`.
- Block: on a branch with `docs/arqsoft/demo/arq-contract-break.patch` the build is red in `Contract gate`; `run.txt` shows non-zero values and `can-i-deploy.txt` shows `Computer says no` for `lms-lendings` → `lms-books`, as in the manual run of `a9fa160`.

## Risks

- Testcontainers in the Jenkins container: the containers start on the host Docker daemon. The pipeline sets `TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal` (Docker Desktop). If `Verify` fails on container connection, this is an environment fault, not a gate result; record it and fix the override.
- Build time: four `verify` runs plus six contract runs; the job timeout is 60 minutes.
- Two executors are shared with the ODSOFT jobs and the load campaign; `disableConcurrentBuilds()` is set.
- `lms-books` and `lms-authnusers` are not run through `verify` in this job (their own jobs do it), but their contract tests run in the gate.

## How to verify

Not run by the fixer (no Jenkins reload, no builds). Steps for the verifier:

1. Reload the configuration so that the job exists:
   ```sh
   cd infra/jenkins && docker compose up -d --build
   ```
   (or *Manage Jenkins → Configuration as Code → Reload*). Confirm the job `arqsoft-ci` exists. The branches must be pushed to `GIT_REPO_URL`.
2. Demonstrated pass: run *Build Now* on `arqsoft-ci/improve%2Fp2` (or the branch that contains `976917c`). Pass criteria: build `SUCCESS`; stages `Verify`, `Contract gate` and `Deployable` green; the archived `target/arqsoft-contracts/run.txt` has `local 0`, `verification 0`, `can-i-deploy 0`; `can-i-deploy.txt` has `Computer says yes`.
3. Demonstrated block on a throwaway branch:
   ```sh
   git switch -c demo/u7-contract-break improve/p2
   git apply docs/arqsoft/demo/arq-contract-break.patch
   git commit -am "Rename CopyPayload.title to bookTitle to demonstrate the U7 contract gate block"
   git push -u origin demo/u7-contract-break
   ```
   Wait for the branch scan (2 min) or run *Scan Multibranch Pipeline Now*. Pass criteria for the block: build `FAILURE` in `Contract gate`; `Deployable` not run; `run.txt` has `local 1`, `verification 1`, `can-i-deploy 1`; `broker-lms-books.txt` contains `Actual map is missing the following keys: title`; `can-i-deploy.txt` has `Computer says no`. `Verify` stays green, because the patch also updates the unit test of lms-books, so only the contract gate catches the change.
4. Optional additive case: the same steps with `docs/arqsoft/demo/arq-contract-additive.patch` must give `SUCCESS`.
5. Clean up: `git push origin --delete demo/u7-contract-break`, `git branch -D demo/u7-contract-break`. Store the console logs and the archived artifacts under `docs/arqsoft/raw/44-contracts/<date>-<sha>-u7-pass/` and `...-u7-block/`.

Local sanity check (done by the fixer): `sh -n infra/contracts/arq-pacts.sh`; the `tar` stream into `pactfoundation/pact-cli:1.5.0.5` extracted the four pact files of `lms-readers`; `/usr/bin/pact-broker` exists in that image; `casc.yaml` parses as YAML.
