# Quick-start: guard a method with a flag in 15 minutes

You need JDK 21, Maven, this repository, and a Spring Boot 3.x application (a fresh one from
https://start.spring.io with "Spring Web" is fine).

## 1. Start FlagShip (2 minutes)

```bash
cd flagship
mvn install -DskipTests          # also puts the starter in your local Maven repository
java -jar flagship-server/target/flagship-server-1.0.0-SNAPSHOT-exec.jar
```

Open http://localhost:8080 and sign in as `alice` / `alice123`. Open project **Demo shop**. The
**Environments** table shows the SDK key of each environment; Development's is `sdk-demo-development`.

## 2. Create a flag (1 minute)

Click **+ New flag**, enter key `hello-world`, type `BOOLEAN`, and click **Create flag**. It serves
`off` everywhere for now.

## 3. Add the starter to your application (2 minutes)

`pom.xml`:

```xml
<dependency>
  <groupId>io.flagship</groupId>
  <artifactId>flagship-spring-boot-starter</artifactId>
  <version>1.0.0-SNAPSHOT</version>
</dependency>
```

`src/main/resources/application.properties`:

```properties
flagship.server-url=http://localhost:8080
flagship.sdk-key=sdk-demo-development
management.endpoints.web.exposure.include=health,flagship
```

(If your app also runs on 8080, add `server.port=8081`.)

## 4. Guard a method (3 minutes)

```java
import io.flagship.spring.aop.FeatureFlag;
import org.springframework.stereotype.Service;

@Service
public class GreetingService {

    @FeatureFlag(value = "hello-world", fallback = "oldGreeting", userKey = "#user")
    public String greet(String user) {
        return "Hello from the new code, " + user + "!";
    }

    public String oldGreeting(String user) {
        return "Hi " + user;
    }
}
```

```java
import org.springframework.web.bind.annotation.*;

@RestController
public class GreetingController {
    private final GreetingService greetings;

    public GreetingController(GreetingService greetings) {
        this.greetings = greetings;
    }

    @GetMapping("/greet")
    public String greet(@RequestParam String user) {
        return greetings.greet(user);
    }
}
```

Rules for `@FeatureFlag`: the method must be public and called from another bean (standard Spring
AOP proxies). The fallback method takes the same parameters. Without a fallback, the method is
skipped and returns `null`/`0`/`false`/`Optional.empty()`; use `onDisabled = THROW` to get a
`FeatureDisabledException` instead.

## 5. Try it (2 minutes)

```bash
curl "localhost:8081/greet?user=sam"        # Hi sam
```

In the admin app, open `hello-world` → **Development** tab. Under **1 · Individual users**, put
`sam` in "Always serve on to", type a reason, and click **Save targeting**.

```bash
curl "localhost:8081/greet?user=sam"        # Hello from the new code, sam!   (no restart)
curl "localhost:8081/greet?user=kim"        # Hi kim
```

Then tick **Split everyone not matched above**, set `on` to 20 and `off` to 80, and save: about one
user in five gets the new code, and each user always gets the same answer. Press **Kill this
feature now** to switch it off for everyone within a second.

`curl localhost:8081/actuator/flagship` lists the loaded flags and the last sync time.

## Without the annotation

Inject `FlagClient` anywhere:

```java
EvaluationContext ctx = EvaluationContext.builder(userId).attribute("country", "BD").build();
boolean on = flagClient.isEnabled("hello-world", ctx);
String banner = flagClient.stringValue("banner-text", ctx, "Welcome!");
flagClient.track("purchase", ctx);          // goal event for experiment reports
```

## Configuration reference

| Property | Default | Meaning |
|---|---|---|
| `flagship.server-url` | `http://localhost:8080` | FlagShip server |
| `flagship.sdk-key` | none | Environment SDK key. Without it the client runs offline and returns code defaults |
| `flagship.enabled` | `true` | Turn the starter off |
| `flagship.snapshot-file` | `~/.flagship/snapshot-<hash>.json` | Where the last snapshot is saved |
| `flagship.startup-timeout` | `2s` | Startup wait for the server, capped at 2 s |
| `flagship.streaming.enabled` | `true` | Server-Sent Events; when false, polling only |
| `flagship.polling.interval` | `30s` | Poll interval while the stream is down |
| `flagship.events.enabled` | `true` | Send exposures, goals and usage counts |
| `flagship.events.flush-interval` | `10s` | How often events are sent |
| `flagship.aspect.enabled` | `true` | Register the `@FeatureFlag` aspect |

To set user attributes for `@FeatureFlag` (for example country or plan), declare a bean that
implements `io.flagship.spring.EvaluationContextProvider`; the starter's default (Spring Security
principal, or anonymous) backs off. See `flagship-sample-app` for an example.
