package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.config.impl.DatabaseImpl;
import com.ratchetrelay.ui.model.setup.DatabaseConfig;
import com.ratchetrelay.ui.repository.AuditRepository;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.EmailTokenRepository;
import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.repository.LoginMethodRepository;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.repository.impl.AuditRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.ClusterRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.EmailTokenRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.InstallRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.IssuerRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.LoginMethodRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.SettingRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.UnlockMethodRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.UserCertRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.UserRepositoryImpl;
import com.ratchetrelay.ui.support.SecretReference;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The database and its repositories. */
@Configuration(proxyBeanMethods = false)
public class DatabaseConfiguration {

    /** The variables, as messages name them. */
    static final String URL = "RATCHET_UI_DB_URL";

    static final String USERNAME = "RATCHET_UI_DB_USERNAME";

    static final String PASSWORD = "RATCHET_UI_DB_PASSWORD";

    /**
     * Opens the database at start, from {@code RATCHET_UI_DB_URL}, {@code RATCHET_UI_DB_USERNAME}
     * and {@code RATCHET_UI_DB_PASSWORD} (the password may be {@code file:/absolute/path}); the
     * start stops when one is missing or the database cannot be used.
     */
    @Bean(destroyMethod = "close")
    DatabaseImpl database(RatchetUiConfiguration ui) {
        return DatabaseImpl.open(config(ui.db()));
    }

    /**
     * The database from the properties.
     *
     * @param db the properties
     * @return the config
     * @throws IllegalStateException when one is missing or not valid (never naming the password)
     */
    static DatabaseConfig config(RatchetUiConfiguration.Db db) {
        String url = given(db.url());
        String username = given(db.username());

        if (url == null || username == null) {
            throw new IllegalStateException(
                    "Cannot start: "
                            + (url == null ? URL : USERNAME)
                            + " is not set. Ratchet UI needs a PostgreSQL database: "
                            + URL
                            + " (jdbc:postgresql://host:port/database), "
                            + USERNAME
                            + " and "
                            + PASSWORD
                            + " (the password, or file:/absolute/path to a file holding it)");
        }

        // Kept as given: a password may start or end with a space.
        String password = db.password() == null || db.password().isEmpty() ? null : db.password();

        try {
            return DatabaseConfig.of(
                    url,
                    username,
                    password == null ? "" : SecretReference.resolve(PASSWORD, password));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Cannot start: " + URL + ": " + e.getMessage(), e);
        } catch (IllegalStateException e) {
            throw new IllegalStateException("Cannot start: " + e.getMessage(), e);
        }
    }

    private static String given(String value) {
        return value == null || value.isBlank() ? null : value.strip();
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

    @Bean
    IssuerRepository issuerRepository(Database database) {
        return new IssuerRepositoryImpl(database);
    }
}
