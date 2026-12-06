package com.ratchetrelay.ui.user;

import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.mail.Mailer;
import com.ratchetrelay.ui.setup.SetupService;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.EmailTokenRepository;
import com.ratchetrelay.ui.store.SettingRepository;
import com.ratchetrelay.ui.store.UserRepository;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Users and registration. */
@Configuration(proxyBeanMethods = false)
public class UserConfiguration {

    @Bean
    RegistrationSettings registrationSettings(Environment environment, Database database, SettingRepository settings,
                                              AuditLog audit) {
        return new StoredRegistrationSettings(environment, database, settings, audit);
    }

    /** bcrypt, with the encoder's id stored as a prefix, so a later default rehashes at sign-in. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    SignIns signIns(Database database, UserRepository users, RegistrationSettings registration,
                    PasswordEncoder encoder, AuditLog audit, Clock clock) {
        return new DefaultSignIns(database, users, registration, encoder, audit, clock);
    }

    @Bean
    EmailAddresses emailAddresses(Database database, UserRepository users, EmailTokenRepository tokens,
                                  SignIns signIns, Mailer mailer, SetupService setup, AuditLog audit, Clock clock,
                                  SecureRandom random) {
        return new DefaultEmailAddresses(database, users, tokens, signIns, mailer, setup, audit, clock, random);
    }

    @Bean
    PasswordResets passwordResets(Database database, UserRepository users, EmailTokenRepository tokens,
                                  PasswordEncoder encoder, Mailer mailer, SetupService setup, AuditLog audit,
                                  Clock clock, SecureRandom random) {
        return new DefaultPasswordResets(database, users, tokens, encoder, mailer, setup, audit, clock, random);
    }

    @Bean
    EmailTokenCleanup emailTokenCleanup(EmailTokenRepository tokens, Database database, SetupService setup,
                                        Clock clock) {
        return new EmailTokenCleanup(tokens, database, setup, clock);
    }

    @Bean
    UserAdmin userAdmin(Database database, UserRepository users, PasswordEncoder encoder, AuditLog audit, Clock clock) {
        return new DefaultUserAdmin(database, users, encoder, audit, clock);
    }
}
