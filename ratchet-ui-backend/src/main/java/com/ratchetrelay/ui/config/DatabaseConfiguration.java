package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.config.impl.DatabaseImpl;
import com.ratchetrelay.ui.repository.AuditRepository;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.EmailTokenRepository;
import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.repository.LoginMethodRepository;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.repository.impl.AuditRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.ClusterRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.EmailTokenRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.InstallRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.LoginMethodRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.SettingRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.UnlockMethodRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.UserCertRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.UserRepositoryImpl;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The database and its repositories. */
@Configuration(proxyBeanMethods = false)
public class DatabaseConfiguration {

    @Bean(destroyMethod = "close")
    DatabaseImpl database() {
        return new DatabaseImpl();
    }

    @Bean
    AuditRepository auditRepository(Database database) {
        return new AuditRepositoryImpl(database);
    }

    @Bean
    LoginMethodRepository loginMethodRepository(Database database) {
        return new LoginMethodRepositoryImpl(database);
    }

    @Bean
    InstallRepository installRepository(Database database) {
        return new InstallRepositoryImpl(database);
    }

    @Bean
    SettingRepository settingRepository(Database database) {
        return new SettingRepositoryImpl(database);
    }

    @Bean
    UserRepository userRepository(Database database) {
        return new UserRepositoryImpl(database);
    }

    @Bean
    EmailTokenRepository emailTokenRepository(Database database) {
        return new EmailTokenRepositoryImpl(database);
    }

    @Bean
    UnlockMethodRepository unlockMethodRepository(Database database) {
        return new UnlockMethodRepositoryImpl(database);
    }

    @Bean
    ClusterRepository clusterRepository(Database database) {
        return new ClusterRepositoryImpl(database);
    }

    @Bean
    UserCertRepository userCertRepository(Database database) {
        return new UserCertRepositoryImpl(database);
    }
}
