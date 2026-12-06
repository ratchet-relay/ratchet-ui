package com.ratchetrelay.ui.user;

import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.SettingRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** Users and registration. */
@Configuration(proxyBeanMethods = false)
public class UserConfiguration {

    @Bean
    RegistrationSettings registrationSettings(Environment environment, Database database, SettingRepository settings,
                                              AuditLog audit) {
        return new StoredRegistrationSettings(environment, database, settings, audit);
    }
}
