---
status: accepted
---

# Strangler Fig migration behind lms-gateway

Author: diogo.

The monolith is migrated incrementally with the Strangler Fig pattern. A new experience-layer service, `lms-gateway` (Spring Cloud Gateway), is the single entry point for clients. For each client path of the monolith, the gateway routes the request either to the monolith or to the service that now owns the capability. The existing paths (`/api/books`, `/api/authors`, `/api/genres`, `/api/readers`, `/api/lendings`; for example `monolith/src/main/java/pt/psoft/g1/psoftg1/lendingmanagement/api/LendingController.java:46` at `f0a1b4d`) are served unchanged as version 1. The migration order is in `docs/arqsoft/add.md` §9: catalogue and identity first (supplied services), then readers and lendings; notifications stay in the monolith.

## Drivers

- Strangler Fig constraint of the project statement (`docs/arqsoft/quality-scenarios.md`, constraints).
- QS-COMPAT-02 and QS-COMPAT-03: existing clients keep working while ownership moves.
- QS-AVAIL-03: each migrated capability is isolated from faults of the remaining monolith.

## Considered options

- **Strangler Fig with Spring Cloud Gateway (chosen).** Pros: incremental, reversible per route; the gateway runs on the JVM stack of the other services and can be versioned, tested and configured like them; route predicates and filters are code. Cons: one more hop on every request (risk R8 of add.md §10); one more deployable with two instances.
- **Big-bang rewrite.** Pros: no period with two implementations; no routing element. Cons: no delivery until every capability is rewritten; a single cut-over with high risk; violates the Strangler Fig constraint.
- **Routing with nginx or Traefik.** Pros: lower memory per instance; Traefik is already used for the ODSOFT rollouts (#55, #56). Cons: routing rules live in proxy configuration instead of application code; request transformation for the `/api/v2` cases needs plugins; the experience layer of ADR 0009 would be split between a proxy and another service. Traefik stays the edge for the ODSOFT rollout of lms-books and is not reused as the ARQSOFT routing façade.

## Consequences

- A capability moves by changing one route. Reverting the route returns the traffic to the monolith while the monolith still has the code.
- Clients see one base URL and unchanged v1 paths during and after the migration.
- The gateway is on every request path; it must run with at least two instances (add.md §6.2).
- The monolith keeps the notifications capability and consumes lending events (ADR 0005); it reads no data of other services.

## Residual risks

- Extra latency of one hop on the hot paths of QS-PERF-01 (add.md §10, R8), to be measured by #45.
- While a route still points to the monolith and the data has already moved, the two implementations can disagree. Each capability is therefore moved together with its data (ADR 0004), never the route alone.

## Revisit when

- #45 shows that the gateway hop alone breaks the p95 limit of QS-PERF-01.
- Notifications move to their own service; the monolith route is then removed and the pattern is complete.

## Where it applies

`lms-gateway`, all client traffic. Views: `docs/arqsoft/views/c4-l2-containers.png`, `docs/arqsoft/views/deployment-lms-arq.png`.
