# FlagShip

A self-hosted feature-flag and gradual-rollout platform, plus a Spring Boot starter that an
application adds as one dependency. Rules are streamed to every application and evaluated
locally, so checks take about a microsecond and keep working while the flag server is down.

CSE444 course project 3. The requirements are in `CSE444_Course_Projects.docx`.

| Doc | What it covers |
|---|---|
| [docs/QUICKSTART.md](docs/QUICKSTART.md) | Add the starter to a fresh Spring Boot app and guard a method (QA5) |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Modules, data flow, the CAP trade-off, design patterns, the Singleton question |
| [docs/REQUIREMENTS.md](docs/REQUIREMENTS.md) | Each FR and QA, where it is implemented, and which test proves it |
| [docs/QUALITY.md](docs/QUALITY.md) | Measured results for QA1 to QA4 |
| [docs/ASSUMPTIONS.md](docs/ASSUMPTIONS.md) | Choices made where the requirements left room |
| [docs/API.md](docs/API.md) | SDK and admin REST endpoints |

## Modules

```
flagship-core                       rule engine shared by server and client (no Spring)
flagship-client                     plain-Java client: SSE + polling, disk snapshot, batched events
flagship-spring-boot-autoconfigure  auto-configuration, @FeatureFlag aspect, Actuator, Micrometer
flagship-spring-boot-starter        the one dependency applications add
flagship-server                     flag server + admin REST API + admin web app (Thymeleaf)
flagship-sample-app                 a small shop API using the starter
flagship-e2e-tests                  real server + real clients: outage, propagation, consistency
```

## Run it

Requirements: JDK 21 and Maven 3.9+.

```bash
mvn install                     # builds everything and runs all tests (about 2 minutes)

# 1. the server, with demo data, on http://localhost:8080
java -jar flagship-server/target/flagship-server-1.0.0-SNAPSHOT-exec.jar

# 2. the sample app, on http://localhost:8081
java -jar flagship-sample-app/target/flagship-sample-app-1.0.0-SNAPSHOT-exec.jar
curl "localhost:8081/checkout?user=alice"
curl localhost:8081/actuator/flagship
```

Sign in at http://localhost:8080 with one of the demo users:

| User | Password | Role in project `demo` |
|---|---|---|
| admin | admin123 | system admin |
| alice | alice123 | editor |
| bob | bob123 | approver |
| victor | victor123 | viewer |

Try it: as alice, open `new-checkout` in Development and press **Kill this feature now**. The sample
app's `/checkout` switches to the classic checkout within a second. In Production, alice's
rollout change waits until bob approves it under **Changes**.

The server stores data in `./data` (H2). To use PostgreSQL, run with
`--spring.profiles.active=postgres` and set `FLAGSHIP_DB_URL`, `FLAGSHIP_DB_USER` and
`FLAGSHIP_DB_PASSWORD`. A `docker-compose.yml` that starts PostgreSQL and the server is included.
