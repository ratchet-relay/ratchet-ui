package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.config.impl.DatabaseImpl;
import com.ratchetrelay.ui.model.setup.DatabaseConfig;
import com.ratchetrelay.ui.repository.AdminLossRepository;
import com.ratchetrelay.ui.repository.AuditRepository;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.EmailTokenRepository;
import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.repository.LoginMethodRepository;
import com.ratchetrelay.ui.repository.RecoveryRepository;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.repository.impl.AdminLossRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.AuditRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.ClusterRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.EmailTokenRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.InstallRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.IssuerRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.LoginMethodRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.RecoveryRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.SettingRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.UnlockMethodRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.UserCertRepositoryImpl;
import com.ratchetrelay.ui.repository.impl.UserRepositoryImpl;
import com.ratchetrelay.ui.support.SecretReference;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The database and its repositories. */
@Configuration(proxyBeanMethods = false)
public class DatabaseConfiguration {

  /**
   * The database, closed: the setup service opens it at start when its settings are in force, or
   * the wizard's database step does.
   */
  @Bean(destroyMethod = "close")
  DatabaseImpl database(ApplicationEventPublisher events) {
    return new DatabaseImpl(events);
  }

  /**
   * The database from values (resolved from the properties or the named variables).
   *
   * @param url the JDBC URL, or null
   * @param username the user, or null
   * @param password the password, {@code file:/absolute/path}, or null
   * @return the config, empty when the URL or the user is not set
   * @throws IllegalArgumentException when one is not valid (never naming the password)
   */
  public static Optional<DatabaseConfig> config(String url, String username, String password) {
    String u = given(url);
    String user = given(username);

    if (u == null || user == null) {
      return Optional.empty();
    }

    // Kept as given: a password may start or end with a space.
    String p = password == null || password.isEmpty() ? "" : password;

    try {
      String resolved = p.isEmpty() ? "" : SecretReference.resolve("the database password", p);
      return Optional.of(DatabaseConfig.of(u, user, resolved));
    } catch (IllegalStateException e) {
      throw new IllegalArgumentException(e.getMessage(), e);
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

  @Bean
  RecoveryRepository recoveryRepository(Database database) {
    return new RecoveryRepositoryImpl(database);
  }

  @Bean
  AdminLossRepository adminLossRepository(Database database) {
    return new AdminLossRepositoryImpl(database);
  }
}
