package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.BootstrapSettings;
import com.ratchetrelay.ui.DataDirectory;
import java.security.SecureRandom;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The keyring and the master key sources. */
@Configuration(proxyBeanMethods = false)
public class CryptoConfiguration {

    @Bean
    Keyring keyring(SecureRandom random) {
        return new MasterKeyring(random);
    }

    @Bean
    EnvironmentMasterKeySource environmentMasterKeySource(BootstrapSettings settings) {
        return new EnvironmentMasterKeySource(settings);
    }

    @Bean
    FileMasterKeySource fileMasterKeySource(DataDirectory directory, SecureRandom random) {
        return new FileMasterKeySource(directory, random);
    }
}
