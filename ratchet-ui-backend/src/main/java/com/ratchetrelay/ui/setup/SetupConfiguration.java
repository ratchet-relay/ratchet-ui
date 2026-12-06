package com.ratchetrelay.ui.setup;

import com.ratchetrelay.ui.BootstrapSettings;
import com.ratchetrelay.ui.DataDirectory;
import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.auth.LoginMethods;
import com.ratchetrelay.ui.crypto.EnvironmentMasterKeySource;
import com.ratchetrelay.ui.crypto.FileMasterKeySource;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.mail.MailSettings;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.InstallRepository;
import com.ratchetrelay.ui.store.SettingRepository;
import com.ratchetrelay.ui.store.UnlockMethodRepository;
import com.ratchetrelay.ui.store.UserRepository;
import com.ratchetrelay.ui.user.RegistrationSettings;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** The setup service. */
@Configuration(proxyBeanMethods = false)
public class SetupConfiguration {

    @Bean
    DefaultSetupService setupService(
            BootstrapSettings settings,
            DataDirectory dataDirectory,
            Database database,
            InstallRepository installs,
            Keyring keyring,
            EnvironmentMasterKeySource environmentKey,
            FileMasterKeySource fileKey,
            Clock clock,
            SecureRandom random,
            LoginMethods loginMethods,
            RegistrationSettings registration,
            RecoverySettings recovery,
            AuditLog audit,
            UserRepository users,
            MailSettings mail,
            UnlockMethodRepository unlockMethods) {
        return new DefaultSetupService(
                settings,
                dataDirectory,
                database,
                installs,
                keyring,
                environmentKey,
                fileKey,
                clock,
                random,
                loginMethods,
                registration,
                recovery,
                audit,
                users,
                mail,
                unlockMethods);
    }

    @Bean
    RecoverySettings recoverySettings(
            Environment environment,
            Database database,
            SettingRepository settings,
            AuditLog audit) {
        return new StoredRecoverySettings(environment, database, settings, audit);
    }
}
