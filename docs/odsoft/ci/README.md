# CI pipeline per service (ODSOFT P2, criteria 1.1–1.3)

Issue #49. Terms such as *quality gate*, *controlled failure* and *equivalent mutant* are defined in `GLOSSARY.md`.

Each supplied service has its own Jenkins pipeline, stored next to its code:

- `services/lms-books/Jenkinsfile`
- `services/lms-authnusers/Jenkinsfile`

The two files have the same stages. They differ only in the service path and the total-issue limit.

## Stages

```mermaid
flowchart LR
  T["New commit in services/&lt;svc&gt;/**"] --> C[Compile]
  C --> SA[Static analysis<br/>Spotless, Checkstyle, PMD]
  SA --> QG{Quality gate<br/>new ≥ 1 or total ≥ limit}
  QG -- pass --> UT[Unit tests]
  QG -- fail --> X[Build fails]
  UT -- fail --> X
  UT --> PIT{Mutation score<br/>≥ threshold}
  PIT -- fail --> X
  PIT --> A[Archive reports<br/>under the commit ID]
```

| Stage | Command (from the service folder) | Fails when |
|---|---|---|
| Compile | `./mvnw clean compile` | The code does not compile. |
| Static analysis | `./mvnw spotless:check checkstyle:check pmd:check` | A file changed since `origin/main` is not formatted. Checkstyle and PMD only write reports. |
| Quality gate | Jenkins `recordIssues` | The build has 1 or more new issues compared with the latest green `main` build, or the total reaches the limit (lms-books 400, lms-authnusers 200). |
| Unit tests | `./mvnw -Punit test` | An assertion fails. The `unit` profile runs only `**/model/*Test`, with no Spring context, database or Pact. |
| Mutation tests | `./mvnw pitest:mutationCoverage` | The score is below `pitest.mutationThreshold` in the POM (lms-books 70, lms-authnusers 66). |

Every stage is a Maven command, so each result can be reproduced without Jenkins. The only exception is the "new issues" check, which needs an earlier Jenkins build to compare with.

A build runs the stages only if the commit changes the service folder, if it is the first build of the branch, or if someone starts it by hand.

### Traceability

- The build description is `commit <GIT_COMMIT>`.
- The commit is also written into the application as `build.commit` (Spring Boot `build-info`, same as the P1 monolith).
- Reports are archived under `target/ci-reports/<GIT_COMMIT>/`: `checkstyle-result.xml`, `pmd.xml`, `surefire-reports/` and `pit-reports/`. Jenkins also shows them in the *Static analysis*, *Test Result* and *Mutation coverage* views.

## Rules

Each service keeps its own copy of the rules, so one service can change them without affecting the other.

| File | Content |
|---|---|
| `config/checkstyle/checkstyle.xml` | The P1 monolith rules (Google checks), with indentation changed to 4 spaces to match the supplied code. |
| `config/checkstyle/checkstyle-suppressions.xml` | The P1 suppressions. |
| `config/pmd/pmd-ruleset.xml` | The PMD `quickstart` rule set. |
| `lombok.config` | Marks Lombok-generated methods as `@Generated`, so PIT does not mutate them. |
| Spotless (in `pom.xml`) | google-java-format, AOSP style (4 spaces). It checks only files changed since `origin/main`. All code was formatted once, in commit `e65eb10`. |

Alternatives we did not use:

| Option | Why not |
|---|---|
| SonarQube | It needs another server, and its quality gate gives nothing that `recordIssues` does not give for this scope. |
| SpotBugs | It reads bytecode and gives many false positives on Lombok and JPA code. PMD rules are easier to explain and to version. |
| Google style with 2 spaces, as in the monolith | The supplied code uses 4 spaces. With 2 spaces, Checkstyle reported 2178 issues in lms-books and 959 in lms-authnusers, and any edited file would need a full re-indent. |
| A gate on the total only | The supplied code was never checked, so a gate on the total alone would always fail. The "new issues" check blocks new problems, and the total limit stops slow growth. |

## Jenkins

The team Jenkins (`https://vs-gate.dei.isep.ipp.pt:10818/`) did not respond, and GitHub's webhook calls to it timed out from 25 to 28 December. All runs in this document come from a local Jenkins in Docker, configured as code in `infra/jenkins/`:

| File | Content |
|---|---|
| `Dockerfile` | `jenkins/jenkins:lts-jdk21`, plugins, Docker CLI, buildx, Trivy, and optional extra CA certificates |
| `plugins.txt` | Configuration as Code, Job DSL, Pipeline, Multibranch, Git, Warnings NG, Git Forensics, Coverage, JUnit, Stage View |
| `casc.yaml` | Admin user (password from `.env`), 2 executors, the GHCR credentials, the global variable `GHCR_NAMESPACE`, and the jobs `lms-books-ci` and `lms-authnusers-ci` |
| `docker-compose.yml` | Port 8080, the `jenkins_home` volume, the Docker socket, and the GHCR tokens as Compose secrets |
| `.env.example` | All variables of the gitignored `.env`, with placeholder values |
| `extra-ca-certs/` | `*.crt` files, not versioned. Only needed on networks that intercept TLS, such as Zscaler. |

To install and start Jenkins on a new machine, follow the **Setup** section of the root [`README.md`](../../../README.md).

A webhook cannot reach `localhost`, so each job checks GitHub for new commits every 2 minutes. `docker compose down -v` followed by `up -d --build` recreates everything from scratch.

### Opening Jenkins in the browser

| | |
|---|---|
| URL | `http://localhost:8080` |
| User | `admin` (the `JENKINS_ADMIN_ID` in `infra/jenkins/.env`) |
| Password | The `JENKINS_ADMIN_PASSWORD` in `infra/jenkins/.env`. Show it with `grep PASSWORD infra/jenkins/.env`. |
| Jobs | `http://localhost:8080/job/lms-books-ci/` and `http://localhost:8080/job/lms-authnusers-ci/` |

The container must be running: check with `docker ps --filter name=lms-p2-jenkins`. Start it with `docker compose up -d` and stop it with `docker compose down`, both from `infra/jenkins/`. Stopping it keeps the jobs and build history in the `jenkins_home` volume. Only `down -v` deletes them.

Jenkins listens on port 8080 of the machine that runs Docker. Other machines on the same network can open `http://<that machine's IP>:8080`. It is not reachable from the internet.

`.env` is not versioned, so each person who sets up Jenkins gets their own password. To change it, edit `.env` and run `docker compose up -d` again. The admin user is created from `.env` at every start.

To move the jobs to the team Jenkins, it needs JDK 21 as the default `java`, the plugins in `plugins.txt`, and two Multibranch Pipeline jobs with the same names. The script paths are `services/<svc>/Jenkinsfile`. The job names matter, because each branch compares its issues with `<job>/main`.

## Controlled failures

Six branches each add one small change on top of `main`. The patches are in `demo/`. The image-scan demo ran later, as build #3 compared with `main` #11. The registry-auth demo ran as build #1 (#64). The contract demo ran as build #3 (#50).

| Branch | Change | Result in Jenkins (build #3, compared with `main` #5) |
|---|---|---|
| `demo/ci-fail-static` (`5b00220`) | An unused local variable `unused_value` in `Genre.toString()`. | 2 new issues on line 39 (Checkstyle `LocalVariableName`, PMD `LocalVariableNamingConventions`). `ERROR: Static-analysis quality gate failed`. Unit and mutation stages skipped. |
| `demo/ci-fail-unit` (`4363df8`) | `GenreTest.ensureGenreIsSet` expects `"Another genre"`. | 0 new issues. `GenreTest.ensureGenreIsSet:55 expected: <Another genre> but was: <Some genre>`. 60 tests, 1 failure. Mutation stage skipped. |
| `demo/ci-fail-mutation` (`76cda84`) | Removes 6 tests: 4 in `BookTest`, 2 ISBN-10 tests in `IsbnTest`. | 0 new issues, 54 tests pass. `Mutation score of 62 is below threshold of 70`. |
| `demo/ci-fail-image-scan` (`74304f5`) | `lms-books` `BASE_IMAGE` pinned to `eclipse-temurin:21.0.1_12-jre-alpine`. | All earlier stages pass. Image scan: `Total: 2 (CRITICAL: 2)`, `libexpat` CVE-2024-45491 and CVE-2024-45492. Run check skipped. See `../image/README.md`. |
| `demo/ci-fail-contract` (`8cc9ea8`) | The book event publisher sends `bookTitle` instead of `title`. | All earlier stages pass. Provider verification: `Actual map is missing the following keys: title`. `can-i-deploy` and all image stages skipped. See `../contracts/README.md`. |
| `demo/ci-fail-registry-auth` (`218e029`) | `lms-books` publishes from this branch with the credential `ghcr-push-invalid`. | All earlier stages pass. `docker login` gets `denied: denied`. The log shows the token as `****`. See `../registry/README.md`. |

The last case matters most: every test passes, but the mutation gate still catches that the tests got weaker.

To rebuild a demo branch on a newer `main`:

```bash
git switch -C demo/ci-fail-unit main
git apply docs/odsoft/ci/demo/ci-fail-unit.patch
git commit -am "Demo: break GenreTest assertion to fail the unit-test stage"
git push -f -u origin demo/ci-fail-unit
```

## Jenkins runs

Each run is stored in `<svc>/raw/jenkins/<branch>-<commit>-build<n>/`, with `console.txt` and `reports.zip` (the archived reports).

| Job / branch | Build | Commit | Result | Notes |
|---|---|---|---|---|
| lms-books / main | #1 | `39e37da` | Failed | Both first builds downloaded the Maven wrapper into the shared `~/.m2` at the same time (`NoSuchFileException …zip.part`). A rebuild fixed it. |
| lms-books / main | #2 | `39e37da` | Passed | 0 new issues, 791 of 900. 60 tests. PIT 70 % (83/118). |
| lms-authnusers / main | #1 | `39e37da` | Passed | No earlier build to compare with. 387 of 450 issues. 38 tests. PIT 67 % (24/36). |
| lms-books / demo/ci-fail-static | #1 | `e7aa58d` | Failed | 9 new issues instead of 2. See below. |
| lms-books / demo/ci-fail-unit, demo/ci-fail-mutation | #1 | `26da079`, `88f7d5b` | Failed | Same failures as build #3, before the format commit. |
| lms-books / main | #3, #4 | `e65eb10` | Failed | Format commit: 219 issues counted as new. See below. |
| lms-authnusers / main | #2, #3 | `e65eb10` | Failed | Same, 105 issues counted as new. |
| lms-books / main | #5 | `e65eb10` | Passed | After the quality-gate reset. 0 new issues, 327 of 400. |
| lms-authnusers / main | #4 | `e65eb10` | Passed | After the quality-gate reset. 165 of 200. |
| lms-books / demo/* | #3 | see above | Failed | The final controlled failures. |

### Reformatting and the "new issues" check

Warnings NG recognizes an issue across builds by a fingerprint of the nearby source lines. Spotless reformats every file that someone edits. The first static demo edited one line of `Genre.java`, but the reformat moved all its old issues. Jenkins then counted 9 issues as new and 8 as fixed, although only 2 were really new (`demo-ci-fail-static-e7aa58df-build1/new-issues.json`).

To stop this, we formatted all code in both services once (commit `e65eb10`). This also removed many issues, mostly about import order and line length: lms-books went from 791 to 327 and lms-authnusers from 387 to 165. Tests and mutation scores did not change. The total limits were lowered to 400 and 200 to match.

The format commit itself moved every old issue, so its `main` builds failed with 219 and 105 "new" issues. Running the build again does not help, because Jenkins compares only with the last green `main` build. We used the Warnings NG **Reset quality gate** command on the failed build. The next console log records it (`Resetting reference build, ignoring quality gate result for one build`). After the reset, the static demo reported only its 2 real new issues.

## Per-service results

- [lms-books](lms-books/README.md)
- [lms-authnusers](lms-authnusers/README.md)

## Limits

- The runs come from a local Jenkins, not the team Jenkins. `<svc>/raw/local-run/` holds an earlier local Maven run, from before the format commit.
- Two first builds that start at the same time can fail while downloading the Maven wrapper. A rebuild fixes it.
- After any large reformat or rename, the "new issues" check counts old issues as new, and `main` needs a recorded quality-gate reset.
- A build is skipped if its commit does not change the service folder. If a build fails and the next commit touches only another folder, that next build is skipped and looks green. Starting the build by hand runs all stages.
- New commits are found within 2 minutes, not on push.

## Critical evaluation

| Gate | What the evidence shows | Where the gate is weak | Revisit when |
|---|---|---|---|
| Static analysis (1.1) | A new issue blocks the build (`demo/ci-fail-static`); false positives are analysed per rule (`lms-books/README.md` §1.1, `lms-authnusers/README.md` §1.1) | It is a delta gate: 327 and 165 old issues stay. A large reformat or rename makes old issues look new and needs a recorded quality-gate reset (section "Reformatting") | The old issues fall below a level where an absolute limit no longer blocks every build; then lower the total limits step by step |
| Unit tests (1.2) | One failed assertion stops the build before the mutation stage (`demo/ci-fail-unit`) | The stage runs only `**/model` classes; services, controllers and repositories are tested in other stages or not at all in CI | A defect reaches a later stage that a unit test of a service class would have found |
| Mutation tests (1.3) | Weaker tests fail the build although every test passes (`demo/ci-fail-mutation`); scores rose from 17 % to 70 % and from 14 % to 67 % with tests added for the surviving mutants | The score depends on the scope: the Lombok exclusion alone raised lms-books from 44 % to 58 %. With 36 mutants in lms-authnusers, one mutant moves the score by about 3 points | The domain model grows; then raise the threshold to the new measured score, rounded down |

Conditions of applicability. The three stages are cheap (about 17 s together for lms-books, `lms-books/README.md`, "Stage duration"), so they can run on every commit. This holds because PIT mutates only the domain model; a scope that includes services with a Spring context would multiply the cost. The gates catch regressions in the domain classes; they do not show that the services work together, which is the role of the contract stage (`../contracts/README.md`) and the smoke tests.

Validated improvements: the one-time format commit `e65eb10` removed the false "new issues" of reformatting, and the tests added for surviving mutants raised the scores without production changes (per-service READMEs). Not validated: removing `GuardLogStatement` from the PMD rule set and adding `AMQP` to the Checkstyle suppressions (`lms-books/README.md` §1.1) are proposals only.
