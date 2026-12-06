package com.ratchetrelay.ui.user;

import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.crypto.PassphraseKdf;
import com.ratchetrelay.ui.mail.Mailer;
import com.ratchetrelay.ui.setup.SetupService;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.EmailTokenRepository;
import com.ratchetrelay.ui.store.SettingRepository;
import com.ratchetrelay.ui.store.UnlockMethodRepository;
import com.ratchetrelay.ui.store.UserCertRepository;
import com.ratchetrelay.ui.store.UserRepository;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Users and registration. */
@Configuration(proxyBeanMethods = false)
public class UserConfiguration {

    @Bean
    RegistrationSettings registrationSettings(
            Environment environment,
            Database database,
            SettingRepository settings,
            AuditLog audit) {
        return new StoredRegistrationSettings(environment, database, settings, audit);
    }

    /** bcrypt, with the encoder's id stored as a prefix, so a later default rehashes at sign-in. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    SignIns signIns(
            Database database,
            UserRepository users,
            RegistrationSettings registration,
            PasswordEncoder encoder,
            AuditLog audit,
            Clock clock) {
        return new DefaultSignIns(database, users, registration, encoder, audit, clock);
    }

    @Bean
    EmailAddresses emailAddresses(
            Database database,
            UserRepository users,
            EmailTokenRepository tokens,
            SignIns signIns,
            Mailer mailer,
            SetupService setup,
            AuditLog audit,
            Clock clock,
            SecureRandom random) {
        return new DefaultEmailAddresses(
                database, users, tokens, signIns, mailer, setup, audit, clock, random);
    }

    @Bean
    PasswordResets passwordResets(
            Database database,
            UserRepository users,
            EmailTokenRepository tokens,
            PasswordEncoder encoder,
            Mailer mailer,
            SetupService setup,
            AuditLog audit,
            Clock clock,
            SecureRandom random,
            ApplicationEventPublisher events) {
        return new DefaultPasswordResets(
                database, users, tokens, encoder, mailer, setup, audit, clock, random, events);
    }

    @Bean
    EmailTokenCleanup emailTokenCleanup(
            EmailTokenRepository tokens, Database database, SetupService setup, Clock clock) {
        return new EmailTokenCleanup(tokens, database, setup, clock);
    }

    @Bean
    UserAdmin userAdmin(
            Database database,
            UserRepository users,
            PasswordEncoder encoder,
            AuditLog audit,
            Clock clock,
            ApplicationEventPublisher events) {
        return new DefaultUserAdmin(database, users, encoder, audit, clock, events);
    }

    @Bean
    PasskeyRelyingParty passkeyRelyingParty(
            SetupService setup,
            UnlockMethodRepository methods,
            SettingRepository settings,
            Clock clock,
            SecureRandom random) {
        return new SpringPasskeyRelyingParty(setup, methods, settings, clock, random);
    }

    @Bean
    UnlockedKeys unlockedKeys() {
        return new MemoryUnlockedKeys();
    }

    /** Registered with the servlet container by Spring Boot (an HTTP session listener). */
    @Bean
    UnlockedKeysListener unlockedKeysListener(UnlockedKeys keys) {
        return new UnlockedKeysListener(keys);
    }

    @Bean
    UnlockMethods unlockMethods(
            Database database,
            UnlockMethodRepository methods,
            UserRepository users,
            PasskeyRelyingParty relyingParty,
            UnlockedKeys keys,
            Keyring keyring,
            PassphraseKdf kdf,
            PasswordEncoder encoder,
            AuditLog audit,
            Clock clock,
            SecureRandom random,
            UserCertRepository certificates,
            ApplicationEventPublisher events) {
        return new DefaultUnlockMethods(
                database,
                methods,
                users,
                relyingParty,
                keys,
                keyring,
                kdf,
                encoder,
                audit,
                clock,
                random,
                certificates,
                events);
    }

    @Bean
    PendingPasskeyCleanup pendingPasskeyCleanup(
            UnlockMethodRepository methods, Database database, SetupService setup, Clock clock) {
        return new PendingPasskeyCleanup(methods, database, setup, clock);
    }
}
