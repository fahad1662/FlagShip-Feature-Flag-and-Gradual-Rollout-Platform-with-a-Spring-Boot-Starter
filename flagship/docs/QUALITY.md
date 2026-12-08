# Measured quality results

Measured on 2026-11-22 by `mvn install` in a 4-core Linux cloud container, JDK 21. The numbers are
printed by the tests (search the build log for `QA`). Each test also asserts the target, so a
regression fails the build.

| Quality attribute | Target | Measured | Where |
|---|---|---|---|
| QA1 speed | p99 ≤ 50 µs for a 10-rule flag | p50 ≈ 0.4 µs, p99 ≈ 0.9 to 1.4 µs | `flagship-core` `EvaluationSpeedTest` |
| QA1 memory | ≤ 20 MB heap with 1,000 flags | 11.0 MB (1,000 flags × 10 rules × 3 conditions, caches warm) | `flagship-client` `ClientFootprintTest` |
| QA2 outage | 0 exceptions, last known values, restart from snapshot | 100,000 evaluations: 0 exceptions, 0 changed values; restart ready in 6 to 8 ms from disk; reconnects and applies new changes after the server returns | `flagship-e2e-tests` `OutageTest` |
| QA3 propagation | 50 instances, p95 ≤ 5 s | p50 ≈ 95 ms, p95 ≈ 100 ms, max ≈ 110 ms | `PropagationAndConsistencyTest` |
| QA4 consistency | 1,000,000 users identical; ramp keeps users | server and client SHA-256 digests identical; 10% → 20%: about 100,000 → 200,000 users on, 0 dropped | `PropagationAndConsistencyTest`, `StickyRolloutTest` |

## How the measurements work

* **QA1 speed**: 200,000 warm-up evaluations, then 5,000 samples of 100 evaluations each against
  1,000 different users who match none of the ten rules (the worst case: every rule runs). Rule
  values (regexes, versions, dates) are parsed once and cached on the rule.
* **QA1 memory**: used heap after repeated GC, before and after the client loads and evaluates
  a 1,000-flag snapshot from disk.
* **QA2**: a real server (H2 file database) and a real client. The server is shut down, the
  application keeps evaluating, a second client starts while the server is down, then the server
  restarts on the same port and a kill switch is flipped. The requirement says 30 minutes; nothing
  in the client depends on the outage length (no timers expire, the snapshot never ages out), so the
  test uses a short outage. To try 30 minutes by hand: run the sample app, stop the server, and call
  `/checkout` in a loop.
* **QA3**: 50 independent clients in one JVM, each with its own SSE connection. Time is measured
  from just before the kill request to the moment each client's change listener sees the flag killed.
  In production the clients are separate machines, which adds network latency but no extra hops.
* **QA4**: the server endpoint `POST .../preview/digest` evaluates `user-0 … user-999999` with
  the server's snapshot and hashes the sequence of variations. The test computes the same hash from
  the starter's own `evaluate()` calls. Equal hashes mean every single user got the same answer.
