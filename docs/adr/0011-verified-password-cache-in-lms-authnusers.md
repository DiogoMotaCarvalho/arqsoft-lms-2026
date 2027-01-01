---
status: accepted
---

# Verified-password cache in front of BCrypt in lms-authnusers

`POST /api/public/login` of lms-authnusers verifies the password with BCrypt cost 10 (about 65 ms of one core). The bean `passwordEncoder` in `SecurityConfig` is now a `VerifiedPasswordCache` that wraps `BCryptPasswordEncoder`:

| Case | Behaviour |
|---|---|
| Stored hashes, new hashes | BCrypt cost 10, unchanged (`encode` and `User.setPassword` are not affected) |
| First correct login for a stored hash | BCrypt verification; on success, HMAC-SHA256(key, password) is stored in memory under the stored hash |
| Repeated correct login for the same stored hash | HMAC-SHA256 of the password, constant-time comparison (`MessageDigest.isEqual`); no BCrypt |
| Wrong password | Always BCrypt; a wrong password is never stored |
| Password change | The stored hash changes, so the old entry is never used again |

The key is random (`KeyGenerator`, 256 bits), created at start-up, held only in memory, and different in each instance. The cache is a bounded Caffeine cache, default `maximumSize=10000,expireAfterWrite=10m`, configurable through `lms.auth.verified-password-cache.spec` (environment `LMS_AUTH_VERIFIED_PASSWORD_CACHE_SPEC`).

## Drivers

- QS-PERF-01 (U1): at 1.5 × Y, about 80 logins per second need about 5.4 cores of BCrypt; the single host has 12 cores for all services. The login p95 was 20.8 s after the cycle 1 change.
- QS-ELAST-01 (U3): more instances on the same host add no cores, so scaling adds no login capacity.
- QS-PERF-02 (U2): the login CPU competes with the book reads.
- Security guard rail: BCrypt cost ≥ 10 for password storage (OWASP Password Storage Cheat Sheet).

## Considered options

| Option | Pros | Cons | Decision |
|---|---|---|---|
| A. Verified-password cache (keyed HMAC in memory) | Storage stays BCrypt cost 10; online guessing still costs one BCrypt per attempt; removes the CPU of repeated logins | A process-memory dump gives HMAC values, which an attacker can test fast **only** with the in-memory key; up to 10 min of extra memory residency of a value derived from the password | **Chosen** |
| B. BCrypt cost 8 or 9 | Simple | Weakens the stored hashes below OWASP guidance | Rejected |
| C. CPU limits on other services | No security change | Does not add cores; the login alone needs about 5.4 cores; lowers the capacity of the other paths | Rejected |
| D. Bounded login concurrency with fast rejection | Protects the other paths | Converts waiting into errors, so the 1 % error target fails | Rejected |
| E. Token reuse in the k6 workload | Fewest logins | Changes the stimulus | Rejected |
| F. A second host | Real capacity | Not available for the measurements | Revisit condition |

## Consequences

- Repeated logins cost microseconds instead of about 65 ms. The effect depends on the repeat rate of credentials; a workload of unique users each logging in once gains nothing.
- The attack surface of the memory of lms-authnusers grows slightly. The same memory already holds the JWT private key and the plain passwords of requests in progress, so an attacker with a memory dump already has more valuable data.
- A lost cache (restart, new instance) returns to BCrypt cost for the first login per user and instance.

## Revisit conditions

- A security review or a policy that forbids password-derived values in memory beyond the request: remove the wrapper (one bean) or set `maximumSize=0`.
- A second host or a dedicated authentication host (option F).
- Logins mostly by unique users (no benefit from the cache).
