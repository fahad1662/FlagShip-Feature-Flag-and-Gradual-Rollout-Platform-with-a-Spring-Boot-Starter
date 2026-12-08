package io.flagship.spring;

import io.flagship.client.ClientConfig;
import io.flagship.client.FlagClient;
import io.flagship.client.FlagShipClient;
import io.flagship.client.ResilientFlagClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * FR4: registers the FlagShip client when the starter is on the classpath. Every bean backs off
 * ({@link ConditionalOnMissingBean}) if the application defines its own.
 *
 * <p>The client itself is a plain object that knows nothing about Spring; this class is the only
 * place that wires it, which is the inversion of control seen from the framework author's side.
 */
@AutoConfiguration
@ConditionalOnClass(FlagShipClient.class)
@ConditionalOnProperty(prefix = "flagship", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(FlagShipProperties.class)
public class FlagShipAutoConfiguration {

    /** Bean name of the raw client; inject it with {@code @Qualifier(RAW_CLIENT)} if you need its snapshot. */
    public static final String RAW_CLIENT = "flagShipRawClient";

    /**
     * The raw client, which owns the threads and the connection. Closed when the context stops.
     * It is not a default autowiring candidate, so injecting {@link FlagClient} always gets the
     * decorated bean below.
     */
    @Bean(name = RAW_CLIENT, destroyMethod = "close", defaultCandidate = false)
    public FlagShipClient flagShipRawClient(FlagShipProperties props) {
        return FlagShipClient.start(toClientConfig(props));
    }

    /**
     * What applications inject. Decorators (metrics, user-defined) wrap the raw client and the
     * resilience decorator goes outermost, so application code never sees an exception (QA2).
     */
    @Bean
    @ConditionalOnMissingBean(value = FlagClient.class, ignored = FlagShipClient.class)
    public FlagClient flagClient(@Qualifier(RAW_CLIENT) FlagShipClient raw, ObjectProvider<FlagClientDecorator> decorators) {
        FlagClient client = new NonClosingFlagClient(raw);
        for (FlagClientDecorator d : decorators.orderedStream().toList()) {
            client = d.decorate(client);
        }
        return new ResilientFlagClient(client);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.security.core.context.SecurityContextHolder")
    static class SecurityContextProviderConfiguration {
        @Bean
        @ConditionalOnMissingBean
        EvaluationContextProvider flagShipEvaluationContextProvider() {
            return new SecurityEvaluationContextProvider();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingClass("org.springframework.security.core.context.SecurityContextHolder")
    static class AnonymousContextProviderConfiguration {
        @Bean
        @ConditionalOnMissingBean
        EvaluationContextProvider flagShipEvaluationContextProvider() {
            return io.flagship.core.eval.EvaluationContext::anonymous;
        }
    }

    static ClientConfig toClientConfig(FlagShipProperties p) {
        boolean offline = p.isOffline();
        String sdkKey = p.getSdkKey();
        if (!StringUtils.hasText(sdkKey)) {
            if (!offline) {
                org.slf4j.LoggerFactory.getLogger(FlagShipAutoConfiguration.class).warn(
                        "FlagShip: flagship.sdk-key is not set; running offline, every flag returns its code default");
            }
            offline = true;
            sdkKey = "missing";
        }
        Path file = p.getSnapshotFile() != null ? p.getSnapshotFile()
                : Path.of(System.getProperty("user.home"), ".flagship", "snapshot-" + shortHash(sdkKey) + ".json");
        return ClientConfig.builder(p.getServerUrl(), sdkKey)
                .snapshotFile(file)
                .startupTimeout(p.getStartupTimeout())
                .requestTimeout(p.getRequestTimeout())
                .streaming(p.getStreaming().isEnabled())
                .streamIdleTimeout(p.getStreaming().getIdleTimeout())
                .pollInterval(p.getPolling().getInterval())
                .sendEvents(p.getEvents().isEnabled())
                .eventFlushInterval(p.getEvents().getFlushInterval())
                .eventBatchSize(p.getEvents().getBatchSize())
                .eventQueueCapacity(p.getEvents().getQueueCapacity())
                .offline(offline)
                .build();
    }

    private static String shortHash(String value) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d, 0, 6);
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(value.hashCode());
        }
    }
}
