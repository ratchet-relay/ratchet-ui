package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.repository.RecoveryRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.UiAdminService;
import com.ratchetrelay.ui.service.impl.RecoveryServiceImpl;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The recovery service. */
@Configuration(proxyBeanMethods = false)
public class RecoveryConfiguration {

  @Bean
  RecoveryServiceImpl recoveryService(
      RatchetUiConfiguration ui,
      Database database,
      InstallRepository installs,
      RecoveryRepository runs,
      UserRepository users,
      UserCertRepository certificates,
      UiAdminService admins,
      LoginMethodService loginMethods,
      RegistrationSettingService registration,
      RecoverySettingService settings,
      AuditService audit,
      ApplicationEventPublisher events,
      Clock clock,
      SecureRandom random) {
    return new RecoveryServiceImpl(
        ui,
        database,
        installs,
        runs,
        users,
        certificates,
        admins,
        loginMethods,
        registration,
        settings,
        audit,
        events,
        clock,
        random);
  }
}
