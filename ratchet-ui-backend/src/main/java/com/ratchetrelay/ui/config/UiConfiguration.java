package com.ratchetrelay.ui.config;

import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The application's own beans that are not services: the properties, time and randomness. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RatchetUiConfiguration.class)
public class UiConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    SecureRandom secureRandom() {
        return new SecureRandom();
    }
}
