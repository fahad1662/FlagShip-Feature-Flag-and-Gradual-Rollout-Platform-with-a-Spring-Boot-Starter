# Architecture

## The big picture

```
           admin web app (Thymeleaf)        admin REST API (HTTP Basic)
                        \                    /
                         v                  v
   +-------------------------------------------------------------+
   | flagship-server (Spring MVC on virtual threads)              |
   |  ChangeService (Command) -> JPA (H2 / PostgreSQL)           |
   |        | after commit: FlagsChangedEvent (Observer)          |
   |        v                                                     |
   |  SnapshotService (build + cache JSON once per change)        |
   |        v                                                     |
   |  SseHub  --- push "snapshot" event to every subscriber ---+  |
   |  GET /sdk/v1/snapshot (ETag polling)   POST /sdk/v1/events |  |
   +------------------------------------------------------------|--+
                                                                |
            SSE stream (primary) / polling (fallback)           |
                                                                v
   +-------------------------------------------------------------+
   | application with flagship-spring-boot-starter                |
   |  FlagShipClient: AtomicReference<Snapshot>  <- stream thread |
   |        |              \-> SnapshotStore (file on disk)       |
   |        v                                                     |
   |  FlagEvaluator (flagship-core, same code as server preview)  |
   |  @FeatureFlag aspect, FlagClient bean, /actuator/flagship,   |
   |  Micrometer meters, EventProcessor (batched exposures/goals) |
   +-------------------------------------------------------------+
```

* **One evaluator, two places.** `flagship-core` has no Spring dependency. The server uses it for
  previews and digests; the client uses it for every check. Same code and same hashing means the
  answers are identical by construction, and `PropagationAndConsistencyTest` proves it for one
  million users (QA4).
* **Snapshots, not requests.** The server never answers "is flag X on for user Y?" at request time.
  It ships a snapshot of all flags and segments of one environment; the application evaluates
  locally. A server outage can therefore never slow down or break a request (QA2).
* **Push with a safety net.** A change is serialized once and written to every SSE subscriber
  on its own virtual thread. Clients reconnect with exponential backoff and poll (with ETags, so
  unchanged polls cost a 304) whenever the stream is down. A watchdog closes streams that have been
  silent for 45 seconds, because the server sends a heartbeat every 15 seconds.
* **Startup never blocks for long.** The client loads its last snapshot from disk, asks the server
  with a hard 2-second limit, and starts either way (FR6).

## Consistency trade-off (CAP)

During a network partition between the flag server and an application, FlagShip chooses
**availability over consistency** for evaluation:

* Applications always answer, from the last snapshot they saw. They never block or fail because
  the server is unreachable.
* The price is that different instances can briefly disagree: an instance that missed a change
  keeps serving the old rules until it reconnects or polls. The system is **eventually consistent**:
  once connectivity returns, every instance converges on the newest snapshot (the version number
  only grows, and clients ignore older versions that arrive late).
* Bounded staleness when connected: a change reaches streaming instances in about 100 ms
  (measured, see QUALITY.md); without the stream, within one poll interval (30 s by default).
* Writes are the opposite: the server is a single PostgreSQL-backed source of truth (CP for
  changes). If the database is down, nobody can change flags, but every application keeps working.

Why this is the right trade-off here: a flag system that fails closed would turn its own outage
into everyone's outage, which the problem statement names as the risk to avoid. A few seconds of
disagreement during a partition is acceptable for feature flags, and the kill switch path is
optimized (no approval, immediate push) so the window is as small as possible when it matters.

Within one instance, evaluation is consistent: each check reads one immutable snapshot through an
`AtomicReference`, so a request never sees half of an update.

## Design patterns

| Pattern | Where | Why |
|---|---|---|
| **Composite** | `core.rules.Condition` with leaves `AttributeCondition`, `SegmentCondition` and branches `AndCondition`, `OrCondition`, `NotCondition` | Rules are trees of arbitrary depth combined with AND/OR (FR2); client code treats a leaf and a whole tree the same way. |
| **Visitor** | `ConditionVisitor` with `MatchingVisitor` (evaluate), `DescribingVisitor` (text for the admin UI), `ValidatingVisitor` (reject bad rules before saving) | New operations on the rule tree without touching the node classes. The sealed interface makes the compiler check every visitor handles every node. |
| **Chain of Responsibility** | `core.eval.EvaluationHandler` and `Handlers`: KillSwitch → IndividualTargets → SegmentRules → PercentageRollout → DefaultVariation, linked in `FlagEvaluator` | FR2 prescribes a fixed evaluation order where each step either answers or passes on. The order is written once, in one place. |
| **Strategy** | `operators.Operator` (one strategy per operator family, chosen by `OperatorType`); `bucketing.BucketingStrategy` (`Murmur3Bucketing`) | Operators and bucketing vary independently of the evaluator. A new operator is one enum constant plus one class. |
| **Observer** | Server: `FlagsChangedEvent` published by `ChangeService`, handled by `SseHub` after commit. Client: `FlagChangeListener` (used by the Micrometer binder and available to apps) | Decouples "a change happened" from "who needs to know". After-commit delivery means subscribers never see uncommitted data. |
| **Proxy / Decorator** | `FlagShipClient` is a local caching proxy of the server's rules. `ResilientFlagClient`, `MeteredFlagClient` and `NonClosingFlagClient` decorate `FlagClient`; the starter stacks them via `FlagClientDecorator` beans | Cross-cutting behaviour (never throw, count evaluations) is added without changing the client. Apps can add their own decorators. |
| **Command** | `server.service.command.ChangeCommand` with `FlagConfigCommand` and `SegmentCommand`, executed by `ChangeService`; `inverse()` gives the undo command | Changes must be queued for approval, scheduled for later, versioned, and rolled back (FR7). A command with before/after content supports all of that. |
| **Builder** | `EvaluationContext.builder(...)`, `Flag.builder(...)`, `ClientConfig.builder(...)` | Immutable objects with many optional parts. |

### A reasoned position on Singleton

FlagShip has **no hand-written Singleton** (no `getInstance()` with a static field), on purpose:

* The client must be *one per application*, because it owns threads, an HTTP connection and the
  snapshot file. In a Spring app that is guaranteed by the container: the starter registers it as a
  singleton-scoped bean and closes it on shutdown. Lifecycle and uniqueness belong to the container,
  not to the class.
* A static singleton would make tests share state, make it impossible to run two clients in one
  JVM (the QA3 test runs 50, and the e2e tests run a server and an app side by side), and hide the
  dependency from constructors.
* Stateless, immutable helpers are shared as constants (`MatchingVisitor.INSTANCE`,
  `Murmur3Bucketing.INSTANCE`, `FlagShipJson.mapper()`). That is safe because they have no mutable
  state; it is the one place where "only one instance" is a plain optimisation rather than a design
  constraint.

## The starter, seen from the framework author's side

* `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` lists four
  auto-configurations, each guarded by conditions:
  * `FlagShipAutoConfiguration`: `@ConditionalOnClass(FlagShipClient)`, `@ConditionalOnProperty(flagship.enabled)`,
    beans are `@ConditionalOnMissingBean` so an application can replace any of them. The raw client
    is registered with `defaultCandidate = false` so injecting `FlagClient` always gets the decorated one.
  * `FlagShipAspectAutoConfiguration`: `@ConditionalOnClass(Aspect)`, `@ConditionalOnBean(FlagClient)`.
  * `FlagShipMetricsAutoConfiguration`: `@ConditionalOnClass(MeterRegistry)`, `@ConditionalOnBean(MeterRegistry)`, ordered after Boot's metrics auto-configuration.
  * `FlagShipActuatorAutoConfiguration`: `@ConditionalOnClass(Endpoint)`, `@ConditionalOnAvailableEndpoint`.
* `FlagShipProperties` is `@ConfigurationProperties("flagship")`; the configuration processor
  generates metadata so IDEs autocomplete the properties.
* Optional integrations are `<optional>true</optional>` in the auto-configure module; the starter
  POM pulls in AOP and Actuator so "one dependency" gives everything.
* The client (`flagship-client`) knows nothing about Spring; the auto-configuration is the only
  place that creates and wires it. That is inversion of control seen from the other side: the
  library is written so that a container can assemble it.
* The health indicator always reports UP (with sync details), so an orchestrator never restarts
  healthy instances because the flag server is down.

## Server notes

* **Spring MVC with virtual threads** (`spring.threads.virtual.enabled=true`): each SSE connection
  holds a cheap virtual thread rather than a platform thread, so thousands of subscribers are fine
  without switching to WebFlux.
* **Spring Data JPA** entities: `Project`, `Environment`, `FlagEntity` (definition and variations),
  `FlagEnvState` (targeting per environment, usage, "uniform since"), `SegmentEntity`,
  `ChangeRequest` (proposed change with status), `ChangeRecord` (an applied version), `Membership`,
  `AppUser`, `Exposure`, `GoalHit`.
* **Spring Security**: three filter chains. `/sdk/**` is authenticated by SDK key in the controller;
  `/api/**` uses stateless HTTP Basic; the web app uses form login with CSRF. Project roles are
  checked with `@PreAuthorize("@access.has(#projectKey, 'EDITOR')")` and inside services, so the
  web app and the API enforce the same rules.
* **Change control**: every change needs a reason; in environments with approval it waits for a
  different user with the APPROVER role; changes can be scheduled; applying checks that the target
  still matches what the request was based on (optimistic concurrency) and marks it CONFLICT if not.
  Turning a kill switch on bypasses approval; turning it off does not.
* **Admin web app**: server-rendered MVC (controller → model → Thymeleaf view). All writes go
  through the same services as the REST API.
