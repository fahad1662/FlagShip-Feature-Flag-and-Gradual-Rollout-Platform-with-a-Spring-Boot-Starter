package io.flagship.spring.actuate;

import io.flagship.client.FlagClient;
import io.flagship.client.FlagShipClient;
import io.flagship.spring.FlagShipAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.endpoint.condition.ConditionalOnAvailableEndpoint;
import org.springframework.boot.actuate.autoconfigure.health.ConditionalOnEnabledHealthIndicator;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;

/** Actuator endpoint and health indicator (FR4), active only with Spring Boot Actuator. */
@AutoConfiguration(after = FlagShipAutoConfiguration.class)
@ConditionalOnClass(Endpoint.class)
@ConditionalOnBean(FlagShipAutoConfiguration.class)
public class FlagShipActuatorAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnAvailableEndpoint
    public FlagShipEndpoint flagShipEndpoint(@Qualifier(FlagShipAutoConfiguration.RAW_CLIENT) FlagShipClient raw, FlagClient client) {
        return new FlagShipEndpoint(raw, client);
    }

    @Bean
    @ConditionalOnMissingBean(name = "flagShipHealthIndicator")
    @ConditionalOnEnabledHealthIndicator("flagship")
    public FlagShipHealthIndicator flagShipHealthIndicator(@Qualifier(FlagShipAutoConfiguration.RAW_CLIENT) FlagShipClient client) {
        return new FlagShipHealthIndicator(client);
    }
}
