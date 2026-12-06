package com.ratchetrelay.ui.store;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The database and its repositories. */
@Configuration(proxyBeanMethods = false)
public class StoreConfiguration {

    @Bean(destroyMethod = "close")
    PooledDatabase database() {
        return new PooledDatabase();
    }

    @Bean
    InstallRepository installRepository(Database database) {
        return new JdbcInstallRepository(database);
    }

    @Bean
    SettingRepository settingRepository(Database database) {
        return new JdbcSettingRepository(database);
    }

    @Bean
    UserRepository userRepository(Database database) {
        return new JdbcUserRepository(database);
    }

    @Bean
    EmailTokenRepository emailTokenRepository(Database database) {
        return new JdbcEmailTokenRepository(database);
    }

    @Bean
    UnlockMethodRepository unlockMethodRepository(Database database) {
        return new JdbcUnlockMethodRepository(database);
    }

    @Bean
    ClusterRepository clusterRepository(Database database) {
        return new JdbcClusterRepository(database);
    }

    @Bean
    UserCertRepository userCertRepository(Database database) {
        return new JdbcUserCertRepository(database);
    }
}
