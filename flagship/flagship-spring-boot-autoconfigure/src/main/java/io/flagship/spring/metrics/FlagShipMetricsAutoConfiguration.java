package io.flagship.spring.metrics;

import io.flagship.client.FlagShipClient;
import io.flagship.spring.FlagClientDecorator;
import io.flagship.spring.FlagShipAutoConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;

/** Micrometer metrics (FR4), active only when Micrometer and a MeterRegistry are present. */
@AutoConfiguration(after = FlagShipAutoConfiguration.class,
        afterName = {
                "org.springframework.boot.actuate.autoconfigure.metrics.MetricsAutoConfiguration",
                "org.springframework.boot.actuate.autoconfigure.metrics.CompositeMeterRegistryAutoConfiguration",
                "org.springframework.boot.actuate.autoconfigure.metrics.export.simple.SimpleMetricsExportAutoConfiguration"})
@ConditionalOnClass(MeterRegistry.class)
@ConditionalOnBean({MeterRegistry.class, FlagShipAutoConfiguration.class})
public class FlagShipMetricsAutoConfiguration {

    @Bean
    public FlagShipMeterBinder flagShipMeterBinder(@Qualifier(FlagShipAutoConfiguration.RAW_CLIENT) FlagShipClient client) {
        return new FlagShipMeterBinder(client);
    }

    @Bean
    public FlagClientDecorator flagShipMetricsDecorator(ObjectProvider<MeterRegistry> registry) {
        return client -> new MeteredFlagClient(client, registry.getObject());
    }
}
