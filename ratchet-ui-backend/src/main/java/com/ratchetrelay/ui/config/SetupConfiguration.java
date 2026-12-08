package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.config.impl.ConfigFileImpl;
import com.ratchetrelay.ui.config.impl.EnvironmentVariablesImpl;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.crypto.MasterKeySource;
import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.MailSettingService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.impl.RecoverySettingServiceImpl;
import com.ratchetrelay.ui.service.impl.SetupServiceImpl;
import com.ratchetrelay.ui.support.ApiNames;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The setup service, the config file and the environment variables its steps name. */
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
      EnvironmentVariables variables,
      ConfigFile configFile,
      Tls tls) {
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
        variables,
        configFile,
        tls);
  }

  /**
   * The health component {@code blocked}, in the readiness group: out of service while the database
   * or master key in force cannot be used (a rolling deploy then stops at the new copy and keeps
   * the old ones), up otherwise, setup mode included (the wizard must be reachable). Liveness does
   * not include it: a restart would not fix it.
   */
  @Bean
  HealthIndicator blocked(SetupService setup) {
    return () ->
        setup
            .blocked()
            .map(b -> Health.outOfService().withDetail("reason", ApiNames.of(b)).build())
            .orElseGet(() -> Health.up().build());
  }

  @Bean
  EnvironmentVariables environmentVariables() {
    return new EnvironmentVariablesImpl();
  }

  /** The config file where {@link ConfigFileLoader} found it at start. */
  @Bean
  ConfigFile configFile(RatchetUiConfiguration ui) {
    String path = ui.configFile();
    return new ConfigFileImpl(Path.of(path == null ? ConfigFile.NAME : path));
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
