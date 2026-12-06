package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.crypto.EnvironmentMasterKeySource;
import com.ratchetrelay.ui.crypto.FileMasterKeySource;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.MailSettingService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.impl.RecoverySettingServiceImpl;
import com.ratchetrelay.ui.service.impl.SetupServiceImpl;
import com.ratchetrelay.ui.support.DataDirectory;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** The setup service. */
@Configuration(proxyBeanMethods = false)
public class SetupConfiguration {

    @Bean
    SetupServiceImpl setupService(
            BootstrapSettings settings,
            DataDirectory dataDirectory,
            Database database,
            InstallRepository installs,
            Keyring keyring,
            EnvironmentMasterKeySource environmentKey,
            FileMasterKeySource fileKey,
            Clock clock,
            SecureRandom random,
            LoginMethodService loginMethods,
            RegistrationSettingService registration,
            RecoverySettingService recovery,
            AuditService audit,
            UserRepository users,
            MailSettingService mail,
            UnlockMethodRepository unlockMethods) {
        return new SetupServiceImpl(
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
    RecoverySettingService recoverySettings(
            Environment environment,
            Database database,
            SettingRepository settings,
            AuditService audit) {
        return new RecoverySettingServiceImpl(environment, database, settings, audit);
    }
}
