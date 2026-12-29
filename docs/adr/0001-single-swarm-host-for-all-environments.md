# Single Swarm host for all environments

The dev, staging and prod environments run as three separate stacks (`lms-dev`, `lms-staging`, `lms-prod`) on one single-node Docker Swarm on an ISEP on-premises VM. Each stack has its own networks, volumes, secrets and published ports.

We chose this because the project requires parsimonious hardware use (peaks are rare) and the provided VM is free. Swarm gives replicas, overlay networks, native secrets, health checks and `docker service scale`, which later rubric items need.

## Considered options

- **One host per environment**: strong isolation, but three VMs to provision and maintain.
- **Plain Docker Compose with `--scale`**: simpler, but no native secrets, rolling updates or rollback policy.
- **Cloud VM or managed service**: no dependency on the ISEP network, but costs money and adds account setup.

## Consequences

- Staging load tests share CPU and memory with prod. Load-test results must state this.
- A host failure stops all environments.
- Both lms-books instances share the uploads volume only because there is one node. A multi-node Swarm needs NFS or object storage.

> Partly superseded by ADR 0002: the stacks run on a stand-in host until a remote host is available. The single-Swarm design stays.
