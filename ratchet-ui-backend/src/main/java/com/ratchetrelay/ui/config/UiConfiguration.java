package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.support.BootstrapFile;
import com.ratchetrelay.ui.support.DataDirectory;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The application's own beans that are not services: the properties, the data directory, the
 * bootstrap values, time and randomness.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({RatchetUiConfiguration.class, MasterKeyConfiguration.class})
public class UiConfiguration {

    @Bean
    DataDirectory dataDirectory(RatchetUiConfiguration ui) {
        return DataDirectory.open(Path.of(ui.dataDir()));
    }

    @Bean
    BootstrapSettings bootstrapSettings(
            RatchetUiConfiguration ui,
            MasterKeyConfiguration masterKey,
            DataDirectory dataDirectory) {
        return new BootstrapSettings(ui, masterKey, new BootstrapFile(dataDirectory));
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
