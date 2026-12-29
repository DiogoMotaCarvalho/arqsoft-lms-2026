---
status: accepted
---

# Stand-in host instead of a remote host

The dev, staging and prod stacks run on a **stand-in host**, not on a remote host. The stand-in host is an Ubuntu container with its own Docker daemon and single-node Swarm, built from `infra/remote/`, on the same laptop as Jenkins. Jenkins and developers reach it only with `DOCKER_HOST=ssh://deploy@<host>`, with an SSH key credential and a pinned host key. The single-Swarm design of ADR 0001 stays the same. Only the host changes.

We chose this because no remote host is available. The ISEP on-premises VM needs the ISEP VPN, and the VPN cannot be installed on the company laptop that runs Jenkins. The Azure for Students signup failed. The ODSOFT statement allows any VM or cloud environment, but rubric 3.3 requires a **remote** Docker server. So this decision costs part of the 3.3 grade. We accept this cost knowingly.

## Considered options

- **ISEP on-premises VM** (ADR 0001): free and provided, but not reachable without the VPN.
- **Cloud VM (Azure for Students, Oracle Cloud Always Free, DigitalOcean)**: no VPN needed, but no account could be created. Oracle ARM also needs `arm64` images, which we do not publish.
- **Reuse the Docker Desktop Swarm of 52-A**: no new work, but no SSH access path, no credential handling and nothing new to show.
- **Local VM (Multipass, UTM)**: more realistic, but virtualization may be blocked on the company laptop.

## Consequences

- The whole access path is real: SSH, key credential, pinned host key, `--with-registry-auth`, endpoint checks from outside the Swarm daemon. Only the network distance is missing.
- `infra/remote/bootstrap.sh` targets a real Ubuntu host and runs unchanged inside the stand-in host. Moving to a real remote host changes only `REMOTE_HOST` and `REMOTE_USER`. No deploy logic changes.
- The stand-in container is privileged (it runs its own Docker daemon). This is acceptable only on a developer machine.
- A laptop failure stops Jenkins and all environments at once.
- All evidence and documentation call it a stand-in host, never a remote host.
- The return path to a real remote host is tracked as a separate issue.
