# Stand-in host (rubric 3.3, partial)

Issue: #66 (part B of #52). Decision record: `docs/adr/0002-stand-in-host-instead-of-a-remote-host.md`. Return path to a real remote host: #67.

> **Limitation, read first.** Rubric 3.3 asks for a deployment to a **remote** Docker server. This project deploys to a **stand-in host**: a Docker server on the same laptop as Jenkins, reached only over SSH. Everything except the network distance is real. We accept a partial 3.3 grade. The reasons are in [Why a stand-in host](#why-a-stand-in-host).

## Why a stand-in host

| Option | Result |
|---|---|
| ISEP on-premises VM (ADR 0001) | Not reachable. It needs the ISEP VPN, and the VPN cannot be installed on the company laptop that runs Jenkins. |
| Azure for Students | The signup failed. |
| Other cloud VM | No account. Oracle Cloud ARM also needs `arm64` images, and we publish only `amd64`. |
| Docker Desktop Swarm of 52-A | No SSH, no credential, no separate host. Nothing new to show. |
| **Stand-in host** (chosen) | Separate Docker daemon and Swarm, reached only over SSH with a key and a pinned host key. The move to a real host changes only parameters. |

The ODSOFT statement allows "other virtual machines or cloud environments available to them". The 3.3 rubric text needs "um servidor Docker remoto". The stand-in host meets every 3.3 evidence item except "remote": identified target, access without exposed secrets, deployment logs, running services, endpoint, deployed version, connectivity checks.

## What it is

```mermaid
flowchart LR
  subgraph L[Company laptop - Docker Desktop]
    subgraph N[Compose network lms-ci]
      J[lms-p2-jenkins<br/>credentials remote-ssh,<br/>remote-known-hosts] -- "ssh deploy@lms-remote:22" --> R
      subgraph R[lms-p2-remote = stand-in host<br/>Ubuntu 24.04, own dockerd, single-node Swarm]
        S1[lms-dev] 
        S2[lms-staging]
        S3[lms-prod]
      end
    end
    D[Developer shell] -- "ssh deploy@127.0.0.1:2222" --> R
    D -- "127.0.0.1:8081 … 10082" --> R
  end
  R -- "pull image@digest<br/>--with-registry-auth" --> G[(GHCR)]
```

| Item | Value |
|---|---|
| Identity | Container `lms-p2-remote`, hostname `lms-remote`, Ubuntu 24.04.5 LTS, Docker Engine 29 (installed by `bootstrap.sh`), single-node Swarm manager |
| SSH from Jenkins | `lms-remote:22` on the `lms-ci` network |
| SSH from the laptop | `127.0.0.1:2222` |
| Application ports | 8081/8082 (prod), 9081/9082 (staging), 10081/10082 (dev), bound to `127.0.0.1` only |
| Users | `admin`: `sudo`, used only for bootstrap. `deploy`: in the `docker` group, used for every deploy. Both use keys only. |
| Docker state | Named volume `jenkins_remote_docker` at `/var/lib/docker`. A restart keeps the Swarm, the stacks and the secrets. |
| Privileged | Yes. It runs its own Docker daemon. This is acceptable only on a developer machine. |

## Files

| File | Content |
|---|---|
| `infra/remote/bootstrap.sh` | Prepares a clean **Ubuntu host**: installs Docker Engine from the Docker apt repository (5 retries per download), starts it, runs `docker swarm init` (the join tokens are not printed), creates the `deploy` user with only its public key, turns off password and root SSH login. Idempotent: a second run changes nothing, writes no file and does not reload `sshd`. It is written for a real VM and runs unchanged on the stand-in host. |
| `infra/remote/bootstrap-test.sh` | Test: first run, second run reports every step as `kept` and changes nothing, `deploy` reaches a Swarm manager over SSH, password login is refused. The deploy public key is shell-escaped before it goes into the remote command. |
| `infra/remote/ssh-setup.sh` | Writes one SSH host alias with a key, `IdentitiesOnly` and a pinned host key (`StrictHostKeyChecking yes`). Used on the laptop and in Jenkins. |
| `infra/remote/Dockerfile`, `entrypoint.sh` | The stand-in host only: Ubuntu 24.04, `sshd`, the `admin` user, the company CA certificates (TLS inspection). Docker is **not** in the image. `bootstrap.sh` installs it. |
| `infra/jenkins/docker-compose.yml` | Service `lms-remote`. Jenkins gets `REMOTE_HOST`, `REMOTE_USER` and two Compose secrets from `infra/remote/keys/`. |
| `infra/jenkins/casc.yaml` | Credentials `remote-ssh` (SSH user + private key) and `remote-known-hosts` (file). Global variables `REMOTE_HOST`, `REMOTE_USER`. |
| `infra/remote/keys/` | Git-ignored. `admin`, `deploy` key pairs and the pinned `known_hosts`. |

The 52-A scripts run with `DOCKER_HOST=ssh://…`. `infra/ci/stack-secrets.sh` is unchanged. Two 52-A files changed. The issue asked for them "unchanged", so this is a deliberate departure:

| File | Change | Why |
|---|---|---|
| `infra/ci/deploy.sh` | New first step `check_docker_host` | Bug fix. Over SSH, an unreachable host was reported as `Missing secret …` for every secret. Now the script stops with `Cannot reach the Docker host …` and the SSH error (user story 11). |
| `infra/stack/deploy-test.sh` | `DEPLOY_HOST` instead of a fixed `localhost`, and the test `unreachable-host` | `DEPLOY_HOST` lets the test check the endpoints of any host. The new test covers the fix above. |

## Access without exposed secrets

- **No Docker TCP port.** The Docker CLI runs `ssh … docker system dial-stdio`. Port 2375/2376 is never open, so no TLS certificates are needed.
- **Key only.** `bootstrap.sh` locks the `deploy` password and writes `PasswordAuthentication no` and `PermitRootLogin no`. Evidence: `raw/stand-in/bootstrap/password-login.txt` (`Permission denied (publickey)`).
- **Pinned host key.** The `known_hosts` entry is written once, after you compare fingerprints by hand. Host-key checking stays on.
- **Secrets stay out of git.** The keys are in the git-ignored `infra/remote/keys/`. Jenkins reads them as Compose secrets (`file:`, because a key has several lines) and holds them as credentials. A `grep` in `raw/stand-in/` for every password of `local.secrets.env`, for `PRIVATE KEY` and for Swarm join tokens (`SWMTKN`) finds nothing. An earlier commit (`6393f64`) contained a join token of a Swarm that no longer exists. The host was recreated from nothing after it, so that token is not valid.
- **Known risk.** The `docker` group is equivalent to root on the host. A leaked `deploy` key gives full control of all environments. Keep the key only in Jenkins and on the developer machine.

## How to set it up

```bash
# 1. Keys (once)
mkdir -p infra/remote/keys
ssh-keygen -t ed25519 -N '' -C lms-admin  -f infra/remote/keys/admin
ssh-keygen -t ed25519 -N '' -C lms-deploy -f infra/remote/keys/deploy

# 2. Remove the 52-A stacks from Docker Desktop (they use the same ports), then start the stand-in host
docker stack rm lms-dev lms-staging lms-prod; docker swarm leave --force
cd infra/jenkins && docker compose up -d --build lms-remote && cd ../..

# 3. Pin the host key, then compare the two fingerprints
ssh-keyscan -p 2222 -t ed25519 127.0.0.1 | awk '{print "lms-remote", $2, $3}' > infra/remote/keys/known_hosts
ssh-keygen -lf infra/remote/keys/known_hosts
docker exec lms-p2-remote ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub

# 4. SSH aliases on the laptop
infra/remote/ssh-setup.sh lms-remote-admin 127.0.0.1 2222 admin  infra/remote/keys/admin  infra/remote/keys/known_hosts lms-remote
infra/remote/ssh-setup.sh lms-remote       127.0.0.1 2222 deploy infra/remote/keys/deploy infra/remote/keys/known_hosts

# 5. Bootstrap (idempotent). The test runs it twice and escapes the key for you:
infra/remote/bootstrap-test.sh lms-remote-admin lms-remote infra/remote/keys/deploy.pub target/bootstrap

# 6. Restart Jenkins so it reads the new credentials
cd infra/jenkins && docker compose up -d --build jenkins && cd ../..

# 7. Secrets and deploy (needs `docker login ghcr.io` with the read-only token)
export DOCKER_HOST=ssh://lms-remote
infra/ci/stack-secrets.sh staging infra/stack/local.secrets.env
infra/ci/deploy.sh staging <commit-sha>
```

Port 2222 is the laptop's way to the stand-in's `sshd`. A real host uses port 22. `ssh-setup.sh` adds `Include config.d/*` at the top of `~/.ssh/config` and writes the alias to `~/.ssh/config.d/`. The key and `known_hosts` go to `~/.ssh/lms/`, never into `config.d/`. Otherwise SSH would read the key as configuration and fail for every host.

**Move to a real remote host (#67).** Run `bootstrap.sh` on the VM. Pin its host key. Set `REMOTE_HOST` and `REMOTE_USER` in `infra/jenkins/.env`. Point the laptop alias at the VM. Remove the `lms-remote` service. Nothing else changes.

## Deploy flow over SSH

`deploy.sh` now checks the Docker host before it does anything else. Before this change, an unreachable host was reported as "Missing secret …" for every secret. That message was wrong.

```mermaid
flowchart TD
  H{docker version<br/>answers on DOCKER_HOST?} -- no --> F0[Fail: Cannot reach the Docker host …<br/>+ SSH error]
  H -- yes --> R{Commit tag in GHCR?}
  R -- no --> F1[Fail: Commit tag … not found]
  R -- yes --> S{Secrets exist on the host?}
  S -- no --> F2[Fail: Missing secret …]
  S -- yes --> D[docker stack deploy --with-registry-auth] --> V[Verify digests + GET /actuator/health on DEPLOY_HOST]
```

| Caller | `DOCKER_HOST` | `DEPLOY_HOST` (endpoint check) |
|---|---|---|
| Developer laptop | `ssh://lms-remote` | `localhost` |
| Jenkins container | `ssh://$REMOTE_USER@$REMOTE_HOST` | `$REMOTE_HOST` |

In both cases, the endpoint check runs outside the stand-in host's Docker daemon.

## Evidence

Commit `51364979…`, images `lms-books@sha256:3578fd98…` and `lms-authnusers@sha256:cde31e4c…`. All files are in `raw/stand-in/`.

All files come from **one continuous run** on 2026-12-29, 16:23–16:34 UTC. `recreate-host.txt` is its main log. It has a UTC timestamp for every step and the full output of both tests. The steps:

1. Docker Desktop has no Swarm, so no 52-A stack is left.
2. Remove the stand-in container and its Docker volume. Start it again.
3. Before bootstrap, `deploy` is refused.
4. Run the bootstrap test.
5. Read the host identity over SSH.
6. Run the deploy test over SSH.
7. Create the staging secrets again. The deploy test removes staging at its end.
8. Deploy dev, staging and prod from inside Jenkins.
9. Read the final state.

| Check | Result | File |
|---|---|---|
| Host recreated from nothing | Before bootstrap: `Permission denied (publickey,password)` for `deploy`. After bootstrap: `Name=lms-remote OS=Ubuntu 24.04 … Swarm=active Manager=true`. | `recreate-host.txt` |
| Bootstrap is idempotent | Second run: every step `kept`, nothing written, `sshd` not reloaded. 11/11 checks pass. | `recreate-host.txt`, `bootstrap/bootstrap-second.txt` |
| Password login | Refused, only `publickey` offered. | `bootstrap/password-login.txt` |
| Controlled failure: unknown commit | **Blocked.** `Commit tag 0000… not found`, `lms-staging` unchanged. | `test-run/unknown-commit.txt` |
| Controlled failure: unreachable host | **Blocked.** `Cannot reach the Docker host ssh://deploy@127.0.0.1:1` + the SSH error. Nothing else runs. | `test-run/unreachable-host.txt` |
| Controlled failure: missing secrets | **Blocked.** `Missing secret lms-dev-…`. | `test-run/missing-secret.txt` |
| Staging, dev, prod recreated from nothing over SSH | 2/2, 1/1, 2/2 instances. Every container has the revision label `51364979…`. All endpoints `UP`. | `recreate-host.txt` (deploy test), `test-run/*-deploy.txt` |
| Deployed version | Running digest = digest of the GHCR commit tag, for both application services in every environment. | `test-run/*-deploy.txt`, `jenkins-deploy.txt` (`expected` / `running` lines) |
| Staging removed while prod runs | Prod stays healthy. | `recreate-host.txt` |
| JWT key of the environment | Token from lms-authnusers accepted (200). Same claims signed with the committed key rejected (401). | `recreate-host.txt` |
| Deploy from Jenkins | From inside `lms-p2-jenkins` as user `jenkins`, with the files behind the two credentials, over `lms-remote:22`: dev, staging and prod. Digests match. All six endpoints on `http://lms-remote:…` `UP`. | `jenkins-deploy.txt` |
| Final state | 3 stacks, 15 services, application services pinned by digest. | `service-ls.txt`, `secret-ls.txt` |
| Endpoints from the laptop | 6/6 `UP` on `127.0.0.1`. | `endpoints-from-laptop.txt` |

Pipeline stages are out of scope (3.1, 3.2). So the Jenkins deploy copied only `infra/ci/`, `infra/stack/lms.yml`, `infra/stack/env/` and `infra/remote/ssh-setup.sh` into the container, without keys or secrets files, and removed them after the run. A pipeline stage will use `withCredentials([sshUserPrivateKey(credentialsId: 'remote-ssh', …), file(credentialsId: 'remote-known-hosts', …)])` and then `ssh-setup.sh`.

## Hosting comparison

| Criterion | Stand-in host (chosen now) | ISEP on-prem VM | Cloud VM (Azure for Students B2s) | Managed container service (Azure Container Apps, AWS ECS) | One host per environment |
|---|---|---|---|---|---|
| Cost | 0 | 0 | ≈ 30 USD/month from a 100 USD credit, less with auto-shutdown | Pay per use, plus registry and network costs | 3× the cost of the chosen host type |
| Setup effort | Low: one Compose service + bootstrap | Medium: VPN, firewall, bootstrap | Medium: account, VM, NSG, bootstrap | High: new deployment model, no Swarm stack file | High: 3 hosts to bootstrap and maintain |
| Remote (rubric 3.3) | **No** | Yes | Yes | Yes | Yes |
| Reachable from Jenkins on the company laptop | Yes (Compose network) | **No** (VPN blocked) | Yes (public SSH) | Yes (cloud API) | Depends on the host type |
| Isolation between environments | Stacks, networks, secrets; shared CPU and memory | Same | Same | Strong (separate apps) | Strong (separate machines) |
| Availability | Laptop on and Docker Desktop running; one failure stops CI and all environments | ISEP infrastructure; one host | Cloud SLA; one host | High, managed | A failure stops one environment |
| Parsimonious hardware | Best: no extra machine | Good: one shared VM | Good: one small VM, stop at night | Good: scale to zero, but more services | Poor: three mostly idle hosts |
| Reuse of the 52-A stack file and scripts | Full | Full | Full | None | Full |

Conclusion: a cloud VM is the best real target for this group, because it is remote and Jenkins can reach it. It was not available. The stand-in host keeps the scripts, credentials and access path identical, so the move (#67) is a parameter change.
