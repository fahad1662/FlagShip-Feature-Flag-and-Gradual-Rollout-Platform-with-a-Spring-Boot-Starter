package io.flagship.e2e;

import io.flagship.sample.CheckoutService;
import io.flagship.sample.SampleApplication;
import io.flagship.spring.actuate.FlagShipEndpoint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static io.flagship.e2e.PropagationAndConsistencyTest.await;
import static org.assertj.core.api.Assertions.assertThat;

/** The sample app with the starter, against a real server: @FeatureFlag reacts to a kill switch in seconds. */
class StarterEndToEndTest {
    @TempDir
    Path tmp;

    @Test
    void annotatedMethodFollowsTheServer() throws Exception {
        try (TestServer server = new TestServer(tmp).start();
             ConfigurableApplicationContext app = new SpringApplicationBuilder(SampleApplication.class).run(
                     "--server.port=0",
                     "--flagship.server-url=" + server.url(),
                     "--flagship.sdk-key=sdk-demo-development",
                     "--flagship.snapshot-file=" + tmp.resolve("sample.json"),
                     "--management.endpoints.web.exposure.include=health,flagship",
                     "--spring.main.banner-mode=off")) {
            CheckoutService checkout = app.getBean(CheckoutService.class);
            // seeded: new-checkout is 100% on in development
            assertThat(checkout.checkout("alice")).startsWith("new");

            server.kill("development", "new-checkout");
            await(Duration.ofSeconds(5), () -> checkout.checkout("alice").startsWith("classic"));

            Map<String, Object> status = app.getBean(FlagShipEndpoint.class).status();
            assertThat(status.get("lastSync")).isNotNull();
            assertThat((List<?>) status.get("flags")).isNotEmpty();
            System.out.println("Actuator /actuator/flagship: connection=" + status.get("connection")
                    + ", flags=" + status.get("flagCount") + ", lastSync=" + status.get("lastSync"));
        }
    }
}
