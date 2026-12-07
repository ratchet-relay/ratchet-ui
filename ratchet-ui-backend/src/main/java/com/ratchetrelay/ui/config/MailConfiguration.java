package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.mail.JakartaSmtpClient;
import com.ratchetrelay.ui.mail.JdkSmtpTls;
import com.ratchetrelay.ui.mail.OutboxMailer;
import com.ratchetrelay.ui.mail.SmtpClient;
import com.ratchetrelay.ui.mail.SmtpTls;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.MailSettingService;
import com.ratchetrelay.ui.service.MailSetupService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.impl.MailSettingServiceImpl;
import com.ratchetrelay.ui.service.impl.MailSetupServiceImpl;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Mail: the settings, the SMTP client, the outbox, and turning mail on by a code. */
@Configuration(proxyBeanMethods = false)
public class MailConfiguration {

    @Bean
    MailSettingService mailSettings(
            RatchetUiConfiguration ui,
            Database database,
            SettingRepository settings,
            Keyring keyring,
            AuditService audit) {
        return new MailSettingServiceImpl(ui, database, settings, keyring, audit);
    }

    @Bean
    SmtpTls smtpTls() {
        return new JdkSmtpTls();
    }

    @Bean
    SmtpClient smtpClient(SmtpTls tls) {
        return new JakartaSmtpClient(tls);
    }

    @Bean(destroyMethod = "close")
    OutboxMailer mailer(MailSettingService settings, SmtpClient smtp, AuditService audit) {
        return new OutboxMailer(settings, smtp, audit);
    }

    @Bean
    MailSetupService mailSetup(
            MailSettingService settings,
            SmtpClient smtp,
            SetupService setup,
            AuditService audit,
            Clock clock,
            SecureRandom random,
            RegistrationSettingService registration) {
        return new MailSetupServiceImpl(settings, smtp, setup, audit, clock, random, registration);
    }
}
