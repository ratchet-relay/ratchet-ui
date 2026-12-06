package com.ratchetrelay.ui.mail;

import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.setup.SetupService;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.SettingRepository;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** Mail: the settings, the SMTP client, the outbox, and turning mail on by a code. */
@Configuration(proxyBeanMethods = false)
public class MailConfiguration {

    @Bean
    MailSettings mailSettings(
            Environment environment,
            Database database,
            SettingRepository settings,
            Keyring keyring,
            AuditLog audit) {
        return new StoredMailSettings(environment, database, settings, keyring, audit);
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
    OutboxMailer mailer(MailSettings settings, SmtpClient smtp, AuditLog audit) {
        return new OutboxMailer(settings, smtp, audit);
    }

    @Bean
    MailSetup mailSetup(
            MailSettings settings,
            SmtpClient smtp,
            SetupService setup,
            AuditLog audit,
            Clock clock,
            SecureRandom random) {
        return new DefaultMailSetup(settings, smtp, setup, audit, clock, random);
    }
}
