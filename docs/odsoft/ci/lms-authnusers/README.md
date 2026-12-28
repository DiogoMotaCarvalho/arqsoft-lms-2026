# lms-authnusers — CI results

Raw results are in `raw/jenkins/` (one folder per Jenkins run) and `raw/local-run/` (an earlier local Maven run, from before the format commit).

## Stage duration (local run)

| Stage | Duration |
|---|---|
| Compile | 3 s |
| Static analysis | 5 s |
| Unit tests | 3 s |
| Mutation tests | 6 s |

## 1.1 Static analysis

Source: Jenkins `lms-authnusers-ci` / `main` #4 (`raw/jenkins/main-e65eb107-build4/`).

| Tool | Issues | Top rules |
|---|---|---|
| Checkstyle | 132 | SummaryJavadoc 39, NonEmptyAtclauseDescription 26, EmptyLineSeparator 20, Indentation 11, NeedBraces 8 |
| PMD | 33 | GuardLogStatement 9, ControlStatementBraces 8, MissingOverride 6, FinalFieldCouldBeStatic 3, UseUtilityClass 2 |

The build fails on 1 or more new issues, or at 200 issues in total. There are 165 now.

How the count changed (Checkstyle + PMD): monolith rules 959 + 54, then 4-space indentation 333 + 54, then all code formatted once (commit `e65eb10`) 132 + 33. The format commit needed a quality-gate reset on `main` #3 (see the main README).

The false positives are the same kinds as in [lms-books](../lms-books/README.md#11-static-analysis). Two rules are specific to this service:

| Rule | Analysis | Action |
|---|---|---|
| Checkstyle `NonEmptyAtclauseDescription` (26) | Empty `@param`/`@return` tags in the upstream factory-method Javadoc of `User`, `Reader` and `Librarian`. | Real documentation debt, but no defect. Keep it. |
| PMD `FinalFieldCouldBeStatic` (3) | `Password.regexValid` and fields in `ApiNinjasConfig`. The findings are correct. | A real issue. Left as is in the supplied code. |

## 1.2 Unit tests

`-Punit` runs 38 tests in 4 classes, all in `**/model`:

| Class | Tests | Status |
|---|---|---|
| `UserTest` | 19 | New |
| `PasswordTest` | 11 | New |
| `NameTest` | 6 | Supplied |
| `PhotoTest` | 2 | Supplied |

`LMSUsersTests` (Spring context) and `TestAuthApi` are not in this stage.

Each new test checks one behavior through the public constructor or methods. For example: a valid password is accepted, a password without an upper-case letter is rejected, the stored password is a BCrypt hash, and a disabled user is reported as locked.

## 1.3 Mutation tests

Scope: `pt.psoft.g1.psoftg1.*.model.*`, excluding Lombok-generated methods.

| Step | Mutants | Killed | Score | Line coverage |
|---|---|---|---|---|
| Before: supplied tests only | 65 | 9 | 14 % | 19 % |
| `UserTest` + `PasswordTest` added | 65 | 34 | 52 % | 56 % |
| Lombok methods excluded (`lombok.config`) | 36 | 23 | 64 % | 58 % |
| Test added for the surviving mutant | 36 | 24 | **67 %** | 58 % |

Threshold: **66**.

Per class (final):

| Class | Mutants | Killed | Survived | No coverage |
|---|---|---|---|---|
| EntityWithPhoto | 2 | 0 | 0 | 2 |
| Librarian | 3 | 0 | 0 | 3 |
| Name | 5 | 5 | 0 | 0 |
| Password | 4 | 4 | 0 | 0 |
| Photo | 1 | 1 | 0 | 0 |
| Reader | 3 | 0 | 0 | 3 |
| StringUtilsCustom | 6 | 2 | 0 | 4 |
| User | 12 | 12 | 0 | 0 |

Surviving mutants:

| Surviving mutant | Cause | Test added |
|---|---|---|
| `User.newUser(…, role)` removed `setName` | The role factory test checked only the authority. | `UserTest.ensureFactoryWithRoleSetsName` |

Before the Lombok exclusion, 6 more mutants survived in `Role.equals`. Lombok generates that method, so the exclusion removed them. They were not equivalent, but testing generated code adds no value.

No mutant survives now. No test runs 12 mutants: the `Librarian` and `Reader` factories and `EntityWithPhoto` have no unit tests yet, so they are the next candidates.

Limits of the metric: with only 36 mutants, one mutant moves the score by about 3 points. That is why the threshold is 66 and not the measured 67: one equivalent mutant in future code should not break the build. This is one point below the "measured score, rounded down" rule used for lms-books.
