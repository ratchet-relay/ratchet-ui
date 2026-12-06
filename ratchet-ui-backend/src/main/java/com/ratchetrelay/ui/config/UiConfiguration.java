package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.support.BootstrapFile;
import com.ratchetrelay.ui.support.DataDirectory;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The application's own beans that are not services: the data directory, the bootstrap values, time
 * and randomness.
 */
@Configuration(proxyBeanMethods = false)
public class UiConfiguration {

    @Bean
    DataDirectory dataDirectory(@Value("${ratchet.ui.data-dir:data}") String path) {
        return DataDirectory.open(Path.of(path));
    }

    @Bean
    BootstrapSettings bootstrapSettings(Environment environment, DataDirectory dataDirectory) {
        return new BootstrapSettings(environment, new BootstrapFile(dataDirectory));
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    SecureRandom secureRandom() {
        return new SecureRandom();
    }
}
