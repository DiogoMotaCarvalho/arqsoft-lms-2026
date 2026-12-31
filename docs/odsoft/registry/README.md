# Image publication to GHCR (rubric 2.2)

Issue: #64 (part B of #51). Part A (image build, scan, run check) is in `../image/README.md`.

Each pipeline on `main` publishes its image to a private GitHub Container Registry (GHCR) package. Then it pulls the image again by digest with a read-only token and starts it.

```mermaid
flowchart LR
  R[Image run check] --> L{Commit tag<br/>in GHCR?}
  L -- no --> P[Push commit tag<br/>+ moving tag main]
  L -- same digest --> S[Skip push]
  L -- other digest --> X[Fail:<br/>Refusing to overwrite]
  P --> D[Record registry digest<br/>description + published.txt]
  S --> D
  D --> V[Image verify<br/>remove local tags, pull by digest<br/>read-only token, compare, health]
```

| Package | Tags |
|---|---|
| `ghcr.io/diogomotacarvalho/lms-books` | `<commit SHA>` (commit tag), `main` (moving tag) |
| `ghcr.io/diogomotacarvalho/lms-authnusers` | `<commit SHA>` (commit tag), `main` (moving tag) |

The namespace comes from `GHCR_NAMESPACE` in `infra/jenkins/.env`. See the Setup section of the root `README.md`.

## Stages

| Stage | Script | Credential | What it does |
|---|---|---|---|
| Image publish (`main` only) | `infra/ci/image-publish.sh` | `ghcr-push` | Reads the manifest of the commit tag in GHCR. No tag: push the commit tag, then `main`. Same image: skip. Other image: fail. Writes `<image>@<registry digest>` to `target/image/published.txt` and to the build description. |
| Image verify (`main` only) | `infra/ci/image-verify.sh` | `ghcr-pull` | Removes the local tags, pulls `<image>@<digest>`, checks that the pulled `RepoDigests` contain the published digest, and runs the same health check as part A. |

Both stages use the token only inside `withCredentials`. The token goes to `docker login --password-stdin` through a pipe, so it is not in the process list. Each stage uses its own `DOCKER_CONFIG` folder in the workspace. A shell `trap` runs `docker logout` and deletes the folder on every exit, also on failure.

The registry digest is the SHA-256 of the raw manifest that GHCR returns (`docker buildx imagetools inspect --raw`). It does not depend on the local image store. With the Docker Desktop containerd store, the local image ID is the same value. With the classic overlay2 store, the local image ID is the config digest, so the script also compares the local `RepoDigests`.

Pushes and registry lookups retry 3 times, 10 s apart. A "not found" answer is final and is not retried.

## Evidence

Raw files are in `<svc>/raw/`. No console log contains `ghp_` or `github_pat_` (checked with `grep -r`). Each login line shows the token as `printf %s ****`.

| Run | Result | Folder |
|---|---|---|
| lms-books `main` #25, commit `41d8a35` | **Success.** Pushed `41d8a35…` and `main`. Registry digest `sha256:a454a3f792d3…`. Verify pulled the same digest. Health `healthy`. | `lms-books/raw/jenkins/main-41d8a352-build25/` |
| lms-authnusers `main` #25, commit `41d8a35` | **Success.** Registry digest `sha256:99c71f26ffd3…`. Verify pulled the same digest. Health `healthy`. | `lms-authnusers/raw/jenkins/main-41d8a352-build25/` |
| lms-books `main` #26, same commit | **Controlled failure: overwrite blocked.** The rebuild of the same commit makes a new JAR, so the image is `sha256:f5f1bce22aca…`. `Commit tag 41d8a35… already points to sha256:a454a3f792d3…. Refusing to overwrite it`. Verify skipped. | `lms-books/raw/jenkins/main-41d8a352-build26/` |
| lms-authnusers `main` #26, same commit | **Controlled failure: overwrite blocked.** Same result. | `lms-authnusers/raw/jenkins/main-41d8a352-build26/` |
| lms-books `demo/ci-fail-registry-auth` #1, commit `218e029` | **Controlled failure: invalid credentials.** The branch uses the credential `ghcr-push-invalid`. `docker login` gets `denied: denied`. The log shows `printf %s ****`, not the value. Patch: `../ci/demo/ci-fail-registry-auth.patch`. | `lms-books/raw/jenkins/demo-ci-fail-registry-auth-218e029a-build1/` |
| Idempotency, lms-books commit `413325b` | **Push skipped.** The script ran by hand in the Jenkins container on the image pulled from GHCR: `already points to sha256:704d4b707590…, the same image: push skipped`. | `lms-books/raw/idempotency.txt` |
| lms-books `main` #18, commit `6edef83` | Failed: `403 Forbidden` on a manifest PUT. See "The 403 on the first push". | `lms-books/raw/jenkins/main-6edef830-build18/` |
| lms-books `main` #23, commit `413325b` | Failed: `Head …/manifests/413325b…: EOF` on the registry lookup. A transient network error. After this run the lookup also retries. | `lms-books/raw/jenkins/main-413325bf-build23/` |

`<svc>/raw/package.json` (visibility `private`) and `<svc>/raw/versions.txt` (all versions, digests and tags) come from the GitHub REST API (`/user/packages/container/<name>` and `/versions`).

| File in a run folder | Content |
|---|---|
| `console.txt` | Full Jenkins log. |
| `published.txt` | `<image>@<registry digest>`, archived per commit under `target/ci-reports/<commit>/image/`. |
| `verify-health.json`, `verify-run-check.log` | Health result and application log of the container started from the pulled image. |

### Idempotency in Jenkins

Every Jenkins run builds the JAR again, so the image of a re-run never has the same digest. A re-run of the same commit is therefore the overwrite case (#26), not the skip case. The skip branch only runs when the local image is the image in GHCR. We showed it by hand (table above). A reproducible build (fixed timestamps in the JAR and the `created` label) would make the skip happen in Jenkins. That is out of scope.

## The 403 on the first push

`main` #18 of lms-books was the first push to the package. The layers and the image manifest `2f8fd699…` were accepted (the package was created at 17:32:12). The next manifest PUT, for the provenance attestation manifest `1a4d27f7…`, got `403 Forbidden`. The image index was not pushed.

| Check | Result |
|---|---|
| Push token scopes (`X-OAuth-Scopes`) | `repo, write:packages`. Correct. |
| Token in Jenkins | The SHA-1 of `/run/secrets/ghcr_push_token` is equal to the value in `.env`. Correct. |
| Package link to the repository | Not linked (`repository` is empty). Not needed for a user-owned package. |
| Same push from the host, then from the Jenkins container, then to a new package | All passed, with the same image index and the same attestation manifest. |
| Proxy (Zscaler) | The same proxy was in place for the passing pushes. |

So the 403 was not reproducible and was not caused by the token, the proxy or the attestation manifest. It happened once, on the first writes to a new package. We record it as a transient GHCR error at package creation.

The failed push left a side effect: the commit tag `6edef83…` points to the image manifest `2f8fd699…`, not to an index. The next runs of that commit (lms-books #20, lms-authnusers #21) failed with `Refusing to overwrite`. This is correct: the overwrite check does not repair a tag. A person must delete such a tag in the GitHub UI.

Changes after the diagnosis (commits `413325b`, `41d8a35`):

- `docker push` and the registry lookup retry 3 times.
- The digest comes from the raw manifest. Before, `--format '{{.Manifest.Digest}}'` printed the whole manifest description for a single-manifest tag, and the old check compared that text.
- The verify stage compares `RepoDigests`, which works with both local image stores.

## Access policy

| Who | Access | How |
|---|---|---|
| Package owner (`DiogoMotaCarvalho`) | Admin, write, read | GitHub account. Packages are user-owned and private. |
| Jenkins publish stage | Write | Credential `ghcr-push`: classic token, scopes `write:packages` **and `repo`**. |
| Jenkins verify stage, deploy targets | Read | Credential `ghcr-pull`: classic token, scope `read:packages` only. |
| Other team members | None by default | The owner adds them in the package settings (*Manage access*), or each member publishes to their own namespace. |

The push token has the `repo` scope because the owner chose to keep it. `write:packages` alone is enough to push. `repo` also gives full read and write access to all private repositories of the owner. If this token leaks, the attacker can change code, not only images. A token with only `write:packages` (and `read:packages`, which it includes) is the least privilege. Fine-grained tokens do not support GHCR packages yet, so a classic token is needed.

Tokens are stored as follows:

| Place | Content |
|---|---|
| `infra/jenkins/.env` (gitignored) | `GHCR_PUSH_TOKEN`, `GHCR_PULL_TOKEN` |
| Compose secrets | Files `/run/secrets/ghcr_push_token` and `/run/secrets/ghcr_pull_token` in the container. Not in the container environment. |
| Jenkins | Credentials `ghcr-push`, `ghcr-pull`, created by JCasC from the secret files. |
| Git | Only names and placeholders (`infra/jenkins/.env.example`). |

**Rotation.** Rotate each token at least every 90 days, and at once when it may have leaked. The current two tokens were shown in a chat transcript during this work. **They must be revoked and replaced before the final submission.** Steps: create new tokens (root `README.md`, Setup), put them in `infra/jenkins/.env`, run `docker compose up -d` in `infra/jenkins`, revoke the old tokens on GitHub, and start a `main` build.

## Tag-overwrite risk

| Fact | Effect |
|---|---|
| GHCR has no immutable tags. | Any holder of a write token can push a different image to an existing commit tag. |
| The moving tag `main` changes on every publish. | `main` never identifies one image. |
| The overwrite check runs only in our pipeline. | It stops our CI from moving a commit tag. It does not stop a person with the token and `docker push`. |
| A digest is the hash of the manifest. | `<image>@sha256:…` always gives the same content. |

Mitigations:

1. Deploy by digest. Each build records `<image>@<digest>` in its description and in `published.txt`. Later deploy issues must use this value, not a tag.
2. Keep write tokens in Jenkins only, with the least scope, and rotate them.
3. Image signing (cosign) would let a target reject an image that CI did not sign. Out of scope for #64.

## Retention policy

- Keep all commit tags. Each tag maps a commit to an image, and a rollback may need it.
- The moving tag `main` stays on the latest `main` image.
- The untagged versions in `versions.txt` are mostly the children of a tagged image index (the platform image manifest and the provenance attestation manifest). **Do not delete them**, or the tagged image breaks.
- Delete by hand, in the package settings, only untagged versions that no tag references (for example after a failed push) and test tags. There is no automatic cleanup (out of scope).

Versions to delete by hand now (they come from this diagnosis): `lms-books:probe`, `lms-books:probe2`, the broken commit tag `6edef83…` in both packages, and the whole test package `lms-probe-tmp`. The push token cannot delete (no `delete:packages` scope), so the owner must do it in the GitHub UI.

## Registry alternatives

| Option | Private images | Auth for CI | Immutable tags | Cost and effort | Decision |
|---|---|---|---|---|---|
| **GHCR** | Yes, free for this use | Classic token with package scopes | No | None: same account as the code | **Chosen.** The code is on GitHub, the OCI `source` label links the image to the repository, and access is managed with the same accounts. |
| Docker Hub | 1 private repository on the free plan | Access token (read/write or read-only) | Only on paid plans | Account per user, pull rate limits | Not chosen: we need 2 or more private repositories. |
| Self-hosted `registry:2` | Yes | Basic auth or a token server that we run | No (by config only) | We run TLS, storage, backup and upgrades | Not chosen: more work, and it must be reachable from the deploy host. |

## Critical evaluation

- **What is shown.** Publication by digest, pull by digest on the target, refusal to overwrite a commit tag from the pipeline, and a failed login that hides the token (§Evidence). The deploy uses the digest, not the tag (`../environments/README.md`, Deploy script), so a later tag overwrite does not change a running environment.
- **Residual risks.** GHCR tags are mutable for any holder of a write token (§Tag-overwrite risk); the overwrite check protects only the pipeline. No image is signed, so the target cannot reject an image that CI did not build. The token rotation and the deletion of the probe tags are listed above as pending owner actions; this document does not record them as done.
- **Conditions of applicability.** The choice of GHCR depends on the code being on GitHub and on two or more private repositories at no cost (§Registry alternatives). A registry that offers immutable tags would remove the main residual risk at the cost of a second account or a paid plan.
- **Revisit when** a second person or system holds a write token, or when images leave this project: then add signing (cosign) and verify the signature in `deploy.sh`. Not implemented.
