# lms-books — CI results

Raw results are in `raw/jenkins/` (one folder per Jenkins run) and `raw/local-run/` (an earlier local Maven run, from before the format commit).

## Stage duration (local run)

| Stage | Duration |
|---|---|
| Compile | 4 s |
| Static analysis | 5 s |
| Unit tests | 3 s |
| Mutation tests | 5 s |

## 1.1 Static analysis

Source: Jenkins `lms-books-ci` / `main` #5 (`raw/jenkins/main-e65eb107-build5/`).

| Tool | Issues | Top rules |
|---|---|---|
| Checkstyle | 200 | LineLength 64, NeedBraces 39, AbbreviationAsWordInName 26, SummaryJavadoc 24, AvoidStarImport 17 |
| PMD | 127 | ControlStatementBraces 39, UnnecessaryAnnotationValueElement 15, MissingOverride 12, GuardLogStatement 9, FinalFieldCouldBeStatic 6 |

The build fails on 1 or more new issues, or at 400 issues in total. There are 327 now.

How the count changed:

| Step | Checkstyle | PMD | Total |
|---|---|---|---|
| Monolith rules (2-space indentation) | 2178 | 196 | 2374 |
| 4-space indentation (rules match the supplied code) | 595 | 196 | 791 |
| All code formatted once (commit `e65eb10`) | 200 | 127 | 327 |
| `demo/ci-fail-static` (controlled failure) | 201 | 128 | 329, of which 2 new, so the build fails |

False positives and noise:

| Rule | Analysis | Action |
|---|---|---|
| Checkstyle `AbbreviationAsWordInName` (26) | Mostly `bookViewAMQP`/`toBookViewAMQP` (protocol name), `photoUUID`, `createAPIKeyScheme`, `LMSBooks`, plus constant-style names such as `BIO_MAX_LENGTH` on instance fields. The protocol and product names are false positives. The constant names show a real issue: instance fields that should be `static final`. | Keep the rule. These issues count only toward the total, not as new. `AMQP` could be added to the suppressions. |
| Checkstyle `SummaryJavadoc`, `JavadocParagraph` | Javadoc in the supplied code is copied from the upstream example. | Noise, not a defect. Keep the rule for new code. |
| Checkstyle `LineLength` (64) | Mostly long string literals and annotations that the formatter cannot wrap. | Real but low value. Keep. |
| PMD `GuardLogStatement` (9) | SLF4J `{}` placeholders already delay string building. The rule only matters for expensive arguments. | False positive in this code. Could be removed from the rule set. |
| PMD `UnnecessaryImport` (was 70) | Real, but harmless. | Removed by the one-time Spotless format (`removeUnusedImports`). |
| "New issues" after a reformat | Old issues in a reformatted file were counted as new: 9 instead of 2 in `demo-ci-fail-static-e7aa58df-build1`. No rule was wrong; the issues had only moved. | All code formatted once, then a quality-gate reset on `main` (see the main README). |

## 1.2 Unit tests

`-Punit` runs 60 tests in 9 classes, all in `**/model`:

| Class | Tests |
|---|---|
| `AuthorTest` | 9 |
| `BioTest` | 6 |
| `BookTest` | 10 |
| `DescriptionTest` | 5 |
| `GenreTest` | 5 |
| `IsbnTest` | 9 |
| `NameTest` | 6 |
| `PhotoTest` | 2 |
| `TitleTest` | 8 |

The supplied book tests (`BookTest`, `DescriptionTest`, `IsbnTest`, `TitleTest`) were in package `model`. We moved them to `pt.psoft.g1.psoftg1.bookmanagement.model`, so the `unit` profile and PIT can find them.

Tests per class, supplied → now (the new ones came from the mutation analysis below): `BookTest` 6 → 10, `IsbnTest` 7 → 9, `TitleTest` 7 → 8, `DescriptionTest` 4 → 5, `GenreTest` 4 → 5, `BioTest` 5 → 6. The other classes did not change.

Integration tests (`*IntegrationTest`) and Pact tests (`CDC.*`) are not in this stage.

## 1.3 Mutation tests

Scope: `pt.psoft.g1.psoftg1.*.model.*`, excluding `*Events` (constants only) and Lombok-generated methods.

| Step | Mutants | Killed | Score | Line coverage |
|---|---|---|---|---|
| Before: book tests in the wrong package (not found) | 161 | 27 | 17 % | 30 % |
| Book tests moved | 161 | 71 | 44 % | 62 % |
| Lombok methods excluded (`lombok.config`) | 118 | 69 | 58 % | 65 % |
| Tests added for surviving mutants | 118 | 83 | **70 %** | 67 % |

Threshold: **70**.

Per class (final):

| Class | Mutants | Killed | Survived | No coverage |
|---|---|---|---|---|
| Author | 16 | 4 | 0 | 12 |
| Bio | 6 | 6 | 0 | 0 |
| Book | 25 | 11 | 0 | 14 |
| Description | 6 | 6 | 0 | 0 |
| EntityWithPhoto | 2 | 2 | 0 | 0 |
| FileUtils | 4 | 0 | 0 | 4 |
| Genre | 6 | 6 | 0 | 0 |
| Isbn | 35 | 33 | 1 | 1 |
| Name | 5 | 5 | 0 | 0 |
| Photo | 1 | 1 | 0 | 0 |
| StringUtilsCustom | 6 | 3 | 0 | 3 |
| Title | 6 | 6 | 0 | 0 |

Surviving mutants and the tests we added for them:

| Surviving mutant | Cause | Test added |
|---|---|---|
| `Book.<init>` removed `setGenre`, `setAuthors`, `setPhotoInternal`, negated `description != null` | No test read the built book. | `BookTest.ensureGenreIsSet`, `ensureAuthorsAreSet`, `ensureDescriptionIsSet`, `ensurePhotoIsSet` |
| `Title`, `Description`, `Bio`, `Genre` setter: changed boundary `>` → `>=` | No test at exactly the maximum length. | `ensure…WithMaximumLengthIsAccepted` in each test class |
| `Isbn.isValidIsbn10` loop boundary, `+` → `-`, negated loop condition | The only valid ISBN-10 in the tests ends in `0`, which hides these changes. | `IsbnTest.ensureIsbn10WithNonZeroCheckDigitIsAccepted` (`0306406152`), `ensureIsbn10WithXCheckDigitIsAccepted` (`080442957X`) |

One mutant still survives, and it is an equivalent mutant: `Isbn.isValidIsbn13`, line 57, negated `isbn == null`. The caller `isValidIsbn` already throws on `null`, so this check never runs and no test can kill the mutant. Deleting the redundant check would remove it, but that is a production change outside this issue.

No test runs 34 mutants: `Author.applyPatch` and `Book.applyPatch`/`removePhoto` (tested only through services and integration tests), `FileUtils.doUploadFile` (file system), `StringUtilsCustom.startsOrEndsInWhiteSpace` (no caller in the model). Unit tests for `applyPatch` would be the next step.

Limits of the metric: the score depends on the scope. Excluding Lombok code raised it from 44 % to 58 % without any new test. Test strength (killed ÷ covered) is 99 %, so the low part of the score comes from code that no test runs, not from weak assertions.
