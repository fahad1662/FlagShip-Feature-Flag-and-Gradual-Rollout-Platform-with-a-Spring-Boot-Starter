package io.flagship.server.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class ServerConfig {
    /** Injected everywhere time matters, so tests can move the clock (hygiene, scheduling). */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
