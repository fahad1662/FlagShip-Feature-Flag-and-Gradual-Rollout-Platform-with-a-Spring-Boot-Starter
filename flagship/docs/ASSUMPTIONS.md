# Assumptions and interpretation choices

Where the course document leaves room, these are the choices made and why.

1. **Tech stack**: Java 21, Spring Boot 3.5, Maven. The document names no version; 3.5 is the
   current 3.x line, with stable APIs for the starter mechanisms the course focuses on.
2. **Server style**: Spring MVC on virtual threads rather than WebFlux (both are allowed). It keeps
   the code imperative and still holds one SSE connection per virtual thread cheaply.
3. **Database**: H2 file database by default so the project runs with no setup; PostgreSQL via the
   `postgres` profile. The schema is created by Hibernate (`ddl-auto=update`); a production
   deployment would use Flyway migrations.
4. **Admin app style**: server-rendered MVC with Thymeleaf (the document allows MVC or MVVM).
5. **Rule editing**: individual targets, rollout percentages, default and kill-switch variation have
   form fields. Rules and segments are edited as JSON, with a plain-English rendering of each rule
   (the Visitor pattern) and validation before saving. A drag-and-drop rule builder was out of
   proportion for the course.
6. **Kill switch semantics**: a killed flag serves its "kill-switch variation" (normally `off`) to
   everyone. Turning a kill switch **on** skips approval even in production, because a bad feature
   must be stoppable in seconds; turning it off again needs approval like any other change.
7. **Approval scope**: approval is a per-environment setting (production has it on by default).
   Segment changes need approval if any environment of the project does, because a segment reaches
   every environment. Flag definitions (name, owner, variations) don't go through approval but are
   validated against every environment's targeting.
8. **"Fully rolled out"**: every user who has a user key gets the same variation in an environment
   (counting targets, rules, rollout weights above zero and the default). A killed flag is not
   "rolled out". Anonymous users (no key) are ignored for this check.
9. **Stale flags**: "not evaluated for 30 days" uses evaluation counts that clients report with
   their event batches; a flag that has never been evaluated counts from its creation date. "Fully
   rolled out for 14 days" is checked in every environment and reported for the first one found.
10. **Experiments**: an exposure is recorded only when a user is assigned by a percentage split
    (flag rollout or a rule's rollout), because only random assignment makes a fair comparison. The
    first exposure per user and flag counts. A conversion is a goal event at or after the exposure.
    The control is the flag's kill-switch variation if it is in the split, otherwise the first
    variation. SRM uses a chi-square test with threshold p < 0.001; significance uses a two-sided
    two-proportion z-test at α = 0.05. Bayesian statistics are out of scope, as the document says.
11. **Rollout precision**: weights are in thousandths of a percent (100,000 buckets), so ramps like
    0.5% are possible. Stickiness when ramping holds for the variation listed first in the split
    (the starter's "percent on" helper always puts `on` first).
12. **Anonymous users**: a context without a user key skips individual targets and percentage
    rollouts (there is nothing stable to hash) and can still match attribute rules.
13. **SDK authentication**: one SDK key per environment, sent as `Authorization: Bearer <key>`.
    Keys can be rotated by a project admin. The SDK key is read-only access to that environment's
    rules and is treated as a secret for editors and above.
14. **Users**: users are created by the demo seeder; a full user-registration flow is out of scope.
    System admins can create projects; project admins manage members.
15. **QA5 adoption** cannot be proven by a unit test. The quick-start was written for it, and the
    sample app follows it exactly; it still needs to be timed with a classmate.
