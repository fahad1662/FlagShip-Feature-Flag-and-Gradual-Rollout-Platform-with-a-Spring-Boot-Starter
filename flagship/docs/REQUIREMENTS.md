# Requirements traceability

Each requirement from the course document, where it lives, and the test that checks it.

## Functional requirements

| # | Requirement | Implementation | Tests |
|---|---|---|---|
| FR1 | Projects with environments; flags of boolean, string, number or JSON type with named variations and a default per environment | `Project`, `Environment` (dev/staging/production created per project), `FlagEntity` + `FlagType`, `Variation`, `FlagEnvState`/`FlagConfig.defaultVariation` | `ValidatorAndAnalysisTest`, `ChangeControlTest`, demo seed |
| FR2 | Fixed order: kill switch, targets, segment rules (equals, in, contains, semver, regex, date before/after; AND/OR), percentage rollout, default | `FlagEvaluator` + `Handlers` (chain), `OperatorType` (20 operators), `Condition` tree | `EvaluationOrderTest`, `OperatorTest` |
| FR3 | Sticky rollouts by hashing flag key and user key; 10% → 20% keeps the first 10% | `Murmur3Bucketing`, ordered bands in `Rollout` | `StickyRolloutTest` (1M users), `PropagationAndConsistencyTest` |
| FR4 | Starter: auto-configured client, typed properties, annotation/aspect, Actuator endpoint with flags and last sync, Micrometer metrics | `FlagShipAutoConfiguration`, `FlagShipProperties`, `@FeatureFlag` + `FeatureFlagAspect`, `FlagShipEndpoint`, `MeteredFlagClient` + `FlagShipMeterBinder` | `FlagShipAutoConfigurationTest`, `StarterEndToEndTest` |
| FR5 | Server pushes changes over SSE with polling fallback; a change reaches every connected app within 5 s | `SseHub`, `SdkController` (`/stream`, `/snapshot` with ETag), client stream loop + poller | `SdkEndpointsTest`, `PropagationAndConsistencyTest` (QA3) |
| FR6 | In-memory snapshot, persisted locally, start from it when the server is unreachable, never wait > 2 s at startup | `FlagShipClient.startup`, `SnapshotStore`, `ClientConfig` caps the timeout at 2 s | `ClientResilienceTest` (black-hole and closed-port servers), `OutageTest` |
| FR7 | Production changes can require a second person; versions with diff, author and reason; restore any version in one action; scheduled changes | `ChangeService`, `ChangeCommand`s, `ChangeRequest`/`ChangeRecord`, `DiffService`, `ScheduledChangeRunner` | `ChangeControlTest` |
| FR8 | Starter batches exposure and goal events; server reports conversion per variation, SRM check, significance test | `EventProcessor` (client), `EventIngestService`, `ExperimentService` (chi-square SRM, two-proportion z-test) | `ExperimentAndHygieneTest`, `SdkEndpointsTest` |
| FR9 | Flags not evaluated for 30 days, or fully rolled out for 14 days, listed as stale with owners | Client reports evaluation counts; `FlagEnvState.lastEvaluatedAt` / `uniformSince`; `HygieneService` | `ExperimentAndHygieneTest.listsStaleFlagsWithOwners` |
| FR10 | Admin web app for projects, flags and segments, with viewer/editor/approver/admin roles per project | `AdminWebController` + Thymeleaf templates, `ProjectRole`, `ProjectAccess`, `SecurityConfig` | `AdminWebTest`, `ChangeControlTest.rolesAreEnforcedPerProject` |

## Quality attributes

| # | Target | Result | Test |
|---|---|---|---|
| QA1 | Ten-rule flag ≤ 50 µs at p99; ≤ 20 MB heap with 1,000 flags | p99 ≈ 1 µs; 11 MB | `EvaluationSpeedTest`, `ClientFootprintTest` |
| QA2 | Server stopped: last known values, normal restart from snapshot, zero exceptions | 100,000 evaluations during outage, 0 exceptions, 0 changed values; restart in < 10 ms from disk; catches up after recovery | `OutageTest` |
| QA3 | Kill switch reaches 50 instances within 5 s at p95 | p95 ≈ 100 ms | `PropagationAndConsistencyTest` |
| QA4 | 1,000,000 users: starter matches server preview exactly; 10% → 20% keeps everyone | identical SHA-256 digests; 0 users dropped | `PropagationAndConsistencyTest`, `StickyRolloutTest` |
| QA5 | A classmate adds the starter and guards a method within 15 minutes | Quick-start written for this; to be timed with a classmate | `docs/QUICKSTART.md` |
