package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.crypto.MasterKeySource;
import com.ratchetrelay.ui.repository.ClusterRepository;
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
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The setup service. */
@Configuration(proxyBeanMethods = false)
public class SetupConfiguration {

    @Bean
    SetupServiceImpl setupService(
            RatchetUiConfiguration ui,
            Database database,
            InstallRepository installs,
            Keyring keyring,
            MasterKeySource masterKeySource,
            Clock clock,
            SecureRandom random,
            LoginMethodService loginMethods,
            RegistrationSettingService registration,
            RecoverySettingService recovery,
            AuditService audit,
            UserRepository users,
            MailSettingService mail,
            UnlockMethodRepository unlockMethods,
            ClusterRepository clusters) {
        return new SetupServiceImpl(
                ui,
                database,
                installs,
                keyring,
                masterKeySource,
                clock,
                random,
                loginMethods,
                registration,
                recovery,
                audit,
                users,
                mail,
                unlockMethods,
                clusters);
    }

    @Bean
    RecoverySettingService recoverySettings(
            RatchetUiConfiguration ui,
            Database database,
            SettingRepository settings,
            AuditService audit) {
        return new RecoverySettingServiceImpl(ui, database, settings, audit);
    }
}
