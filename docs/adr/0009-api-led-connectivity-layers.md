---
status: accepted
---

# API-led connectivity layers

Author: diogo.

The APIs are organized in three layers:

| Layer | Element | Responsibility |
|---|---|---|
| Experience | `lms-gateway` | Single client entry point, routing (ADR 0003), version paths |
| Process | `lms-library-process` | Stories that compose several system services (ADR 0007) |
| System | lms-books, lms-authnusers, lms-readers, lms-lendings | One bounded context each, own data (ADR 0004) |

Single-service operations, for example `GET /api/books/{isbn}`, go from the gateway directly to the system API, without the process layer (`docs/arqsoft/add.md` §2.3). This resolves the conflict between layering and performance in `docs/arqsoft/quality-scenarios.md` §4. Existing paths stay as version 1. A new `/api/v2/...` path is created only for a breaking change (removal or rename); additive changes stay in v1 (QS-COMPAT-02, QS-COMPAT-03).

## Drivers

- C-API-LED constraint (`docs/arqsoft/quality-scenarios.md`).
- QS-COMPAT-01, QS-COMPAT-02, QS-COMPAT-03.
- QS-PERF-01: at most one extra hop on hot paths.

## Considered options

- **Three layers with a bypass of the process layer for single-service operations (chosen).** Pros: composition logic has one home; system APIs stay reusable and unaware of stories; hot paths have one extra hop only. Cons: two kinds of routes in the gateway; the process layer is one more service.
- **Gateway only (experience and system).** Pros: fewer services and hops. Cons: story composition goes into the gateway or into a system service; the gateway becomes a business component, or one system service depends on others.
- **Direct client-to-service calls.** Pros: no extra hop. Cons: clients know every service address and every migration step; the Strangler Fig routing (ADR 0003) and the version paths have no place; no single point for authentication filters.

## Consequences

- Clients depend only on experience paths; system services can change their internal APIs with contract tests (QS-COMPAT-01).
- Breaking changes create `/api/v2` and keep v1, so the gateway may route two versions at once.

## Residual risks

- The gateway hop on every request (add.md §10, R8).
- Two versions of a path must be maintained until v1 is retired.

## Revisit when

- #45 shows that the gateway hop breaks QS-PERF-01.
- The process layer needs to serve more than the multi-service stories, which would suggest a split per channel.

## Where it applies

All HTTP traffic: client → `lms-gateway` → `lms-library-process` or system services. Views: `docs/arqsoft/views/c4-l1-context.png`, `docs/arqsoft/views/c4-l2-containers.png`.
