package io.flagship.spring.aop;

import io.flagship.client.FlagClient;
import io.flagship.spring.EvaluationContextProvider;
import io.flagship.spring.FlagShipAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/** Registers the {@code @FeatureFlag} aspect when AspectJ is present (it is, via the starter). */
@AutoConfiguration(after = {FlagShipAutoConfiguration.class, AopAutoConfiguration.class})
@ConditionalOnClass(name = "org.aspectj.lang.annotation.Aspect")
@ConditionalOnBean(FlagClient.class)
@ConditionalOnProperty(prefix = "flagship.aspect", name = "enabled", havingValue = "true", matchIfMissing = true)
public class FlagShipAspectAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public FeatureFlagAspect featureFlagAspect(FlagClient client, EvaluationContextProvider contextProvider) {
        return new FeatureFlagAspect(client, contextProvider);
    }
}
