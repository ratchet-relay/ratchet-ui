package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.BootstrapSettings;
import com.ratchetrelay.ui.DataDirectory;
import java.security.SecureRandom;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The keyring, the master key sources, and the passphrase KDF. */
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

    /**
     * Argon2id with 64 MiB, 3 iterations, parallelism 1 for new passphrases; {@code
     * ratchet.ui.passphrase.kdf} ({@code m=...,t=...,p=...}) sets others (the tests lower them).
     */
    @Bean
    PassphraseKdf passphraseKdf(
            @Value("${ratchet.ui.passphrase.kdf:m=65536,t=3,p=1}") String parameters) {
        return new Argon2idKdf(KdfParameters.parse(parameters));
    }

    @Bean
    FileMasterKeySource fileMasterKeySource(DataDirectory directory, SecureRandom random) {
        return new FileMasterKeySource(directory, random);
    }
}
