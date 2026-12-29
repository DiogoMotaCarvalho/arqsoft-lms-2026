# Glossary

## Delivery and quality

**Quality gate**
A pass/fail rule that a pipeline stage applies to a measured result. When the rule fails, the pipeline stops and later stages do not run.
_Avoid_: check, threshold (alone)

**Controlled failure**
A failure that we cause on purpose, in a reproducible way, to show that a quality gate blocks progression.
_Avoid_: broken build, red build

**Surviving mutant**
A mutant (a small, deliberate change to the code) that no test detects.
_Avoid_: missed mutation

**Equivalent mutant**
A surviving mutant whose behavior is the same as the original code, so no test can ever detect it.
_Avoid_: false survivor

**Image digest**
The content hash (`sha256:…`) that identifies one exact container image. Two images with the same digest are the same image.
_Avoid_: image ID, version

**Commit tag**
An image tag equal to the full commit SHA that produced the image. A commit tag must always point to the same image digest.
_Avoid_: version tag, release tag

**Moving tag**
An image tag that is allowed to point to a new image digest over time, for example the branch name.
_Avoid_: latest, floating tag

## Environments and hosting

**Environment**
One isolated, complete copy of the system: dev, staging or prod. Each environment has its own data, networks and secrets.
_Avoid_: stage (that is a pipeline step), server

**Remote host**
The Docker server, away from the CI server, that runs all environments.
_Avoid_: VM, target, cluster

**Stand-in host**
A Docker server on the CI machine, reached only over SSH like a remote host, used while no remote host is available. A stand-in host is never a remote host.
_Avoid_: fake remote, local remote, remote host (for the stand-in)

**Application service**
A service that contains our business code, for example lms-books or lms-authnusers. Databases and message brokers are not application services.
_Avoid_: microservice (when infrastructure is included), container

**Instance**
One running copy of an application service in an environment. Staging and prod run at least two instances of each application service.
_Avoid_: replica (outside orchestration config), node, pod
