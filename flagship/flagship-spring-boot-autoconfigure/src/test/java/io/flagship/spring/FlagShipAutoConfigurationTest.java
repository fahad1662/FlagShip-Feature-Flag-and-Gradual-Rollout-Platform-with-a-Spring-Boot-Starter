package io.flagship.spring;

import io.flagship.client.FlagClient;
import io.flagship.client.FlagShipClient;
import io.flagship.client.ResilientFlagClient;
import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.json.FlagShipJson;
import io.flagship.core.model.Flag;
import io.flagship.core.model.FlagType;
import io.flagship.core.model.Snapshot;
import io.flagship.spring.actuate.FlagShipEndpoint;
import io.flagship.spring.aop.FeatureDisabledException;
import io.flagship.spring.aop.FeatureFlag;
import io.flagship.spring.aop.FeatureFlagAspect;
import io.flagship.spring.metrics.MeteredFlagClient;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FlagShipAutoConfigurationTest {
    @TempDir
    Path tmp;

    private ApplicationContextRunner runner() throws Exception {
        Flag on = Flag.builder("new-checkout", FlagType.BOOLEAN).booleanVariations().defaultVariation("on").build();
        Flag off = Flag.builder("dark-mode", FlagType.BOOLEAN).booleanVariations()
                .target("on", "alice").build();
        Snapshot s = new Snapshot("demo", "test", 3, Instant.now(), Map.of(on.key(), on, off.key(), off), Map.of());
        Path file = tmp.resolve("snap.json");
        FlagShipJson.mapper().writeValue(file.toFile(), s);
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(FlagShipAutoConfiguration.class,
                        io.flagship.spring.aop.FlagShipAspectAutoConfiguration.class,
                        io.flagship.spring.metrics.FlagShipMetricsAutoConfiguration.class,
                        io.flagship.spring.actuate.FlagShipActuatorAutoConfiguration.class,
                        AopAutoConfiguration.class))
                .withPropertyValues("flagship.sdk-key=test", "flagship.offline=true",
                        "flagship.snapshot-file=" + file, "management.endpoints.web.exposure.include=*");
    }

    @Test
    void registersResilientClientAspectAndEndpoint() throws Exception {
        runner().run(ctx -> {
            assertThat(ctx.getBean(FlagShipAutoConfiguration.RAW_CLIENT)).isInstanceOf(FlagShipClient.class);
            assertThat(ctx.getBean(FlagClient.class)).isInstanceOf(ResilientFlagClient.class);
            assertThat(ctx).hasSingleBean(FeatureFlagAspect.class);
            assertThat(ctx).hasSingleBean(FlagShipEndpoint.class);
            assertThat(ctx).hasSingleBean(EvaluationContextProvider.class);
            FlagClient client = ctx.getBean(FlagClient.class);
            assertThat(client.isEnabled("new-checkout", EvaluationContext.of("x"))).isTrue();
            assertThat(client.isEnabled("unknown", EvaluationContext.of("x"))).isFalse();
            @SuppressWarnings("unchecked")
            var flags = (java.util.List<Object>) ctx.getBean(FlagShipEndpoint.class).status().get("flags");
            assertThat(flags).hasSize(2);
        });
    }

    @Test
    void backsOffWhenDisabled() throws Exception {
        runner().withPropertyValues("flagship.enabled=false").run(ctx -> {
            assertThat(ctx).doesNotHaveBean(FlagClient.class);
            assertThat(ctx).doesNotHaveBean(FeatureFlagAspect.class);
        });
    }

    @Test
    void backsOffForUserDefinedClient() throws Exception {
        runner().withUserConfiguration(CustomClient.class).run(ctx -> {
            assertThat(ctx.getBean(FlagClient.class)).isSameAs(CustomClient.INSTANCE);
        });
    }

    @Test
    void addsMetricsDecoratorWhenRegistryPresent() throws Exception {
        runner().withBean(MeterRegistry.class, SimpleMeterRegistry::new).run(ctx -> {
            ResilientFlagClient client = (ResilientFlagClient) ctx.getBean(FlagClient.class);
            assertThat(client.delegate()).isInstanceOf(MeteredFlagClient.class);
            client.isEnabled("new-checkout", EvaluationContext.of("u"));
            MeterRegistry r = ctx.getBean(MeterRegistry.class);
            assertThat(r.get("flagship.evaluations").tag("flag", "new-checkout").counter().count()).isEqualTo(1);
            // in a real app MetricsAutoConfiguration binds MeterBinders; here we bind it ourselves
            ctx.getBean(io.flagship.spring.metrics.FlagShipMeterBinder.class).bindTo(r);
            assertThat(r.get("flagship.flags.loaded").gauge().value()).isEqualTo(2);
        });
    }

    @Test
    void featureFlagAnnotationRoutesCalls() throws Exception {
        runner().withUserConfiguration(Services.class).run(ctx -> {
            Checkout checkout = ctx.getBean(Checkout.class);
            assertThat(checkout.checkout("bob")).isEqualTo("new:bob");
            assertThat(checkout.darkMode("bob")).isEqualTo("light:bob");
            assertThat(checkout.darkMode("alice")).isEqualTo("dark:alice");
            assertThat(checkout.optionalFeature("bob")).isEmpty();
            assertThat(checkout.counter("bob")).isZero();
            assertThatThrownBy(() -> checkout.strict("bob")).isInstanceOf(FeatureDisabledException.class);
        });
    }

    @Test
    void startsWithoutSdkKeyAndReturnsDefaults() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(FlagShipAutoConfiguration.class))
                .withPropertyValues("flagship.snapshot-file=" + tmp.resolve("none.json"))
                .run(ctx -> {
                    FlagClient c = ctx.getBean(FlagClient.class);
                    assertThat(c.boolValue("anything", EvaluationContext.of("u"), true)).isTrue();
                });
    }

    @Configuration
    static class CustomClient {
        static final FlagClient INSTANCE = new ResilientFlagClient(FlagShipClient.ofSnapshot(Snapshot.empty()));

        @Bean
        FlagClient flagClient() {
            return INSTANCE;
        }
    }

    @Configuration
    static class Services {
        @Bean
        Checkout checkout() {
            return new Checkout();
        }
    }

    public static class Checkout {
        @FeatureFlag(value = "new-checkout", fallback = "legacy")
        public String checkout(String user) {
            return "new:" + user;
        }

        public String legacy(String user) {
            return "old:" + user;
        }

        @FeatureFlag(value = "dark-mode", fallback = "light", userKey = "#user")
        public String darkMode(String user) {
            return "dark:" + user;
        }

        String light(String user) {
            return "light:" + user;
        }

        @FeatureFlag(value = "dark-mode", userKey = "#user")
        public Optional<String> optionalFeature(String user) {
            return Optional.of("x");
        }

        @FeatureFlag(value = "dark-mode", userKey = "#user")
        public int counter(String user) {
            return 42;
        }

        @FeatureFlag(value = "dark-mode", userKey = "#user", onDisabled = FeatureFlag.OnDisabled.THROW)
        public String strict(String user) {
            return "x";
        }
    }
}
