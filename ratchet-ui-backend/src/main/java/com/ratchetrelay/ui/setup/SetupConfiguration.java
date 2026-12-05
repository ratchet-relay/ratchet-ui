package com.ratchetrelay.ui.setup;

import com.ratchetrelay.ui.BootstrapSettings;
import com.ratchetrelay.ui.DataDirectory;
import com.ratchetrelay.ui.crypto.EnvironmentMasterKeySource;
import com.ratchetrelay.ui.crypto.FileMasterKeySource;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.InstallRepository;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The setup service. */
@Configuration(proxyBeanMethods = false)
public class SetupConfiguration {

    @Bean
    DefaultSetupService setupService(BootstrapSettings settings, DataDirectory dataDirectory, Database database,
                                     InstallRepository installs, Keyring keyring,
                                     EnvironmentMasterKeySource environmentKey, FileMasterKeySource fileKey,
                                     Clock clock, SecureRandom random) {
        return new DefaultSetupService(settings, dataDirectory, database, installs, keyring, environmentKey, fileKey,
            clock, random);
    }
}
