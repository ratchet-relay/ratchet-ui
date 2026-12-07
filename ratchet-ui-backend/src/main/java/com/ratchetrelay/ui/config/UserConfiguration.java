package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.config.impl.UnlockedKeysImpl;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.crypto.PassphraseKdf;
import com.ratchetrelay.ui.job.EmailTokenCleanupJob;
import com.ratchetrelay.ui.job.PendingPasskeyCleanupJob;
import com.ratchetrelay.ui.mail.Mailer;
import com.ratchetrelay.ui.repository.EmailTokenRepository;
import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.security.PasskeyRelyingParty;
import com.ratchetrelay.ui.security.impl.PasskeyRelyingPartyImpl;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.EmailAddressService;
import com.ratchetrelay.ui.service.LockoutGuardService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.MailSettingService;
import com.ratchetrelay.ui.service.PasswordResetService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.SignInService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import com.ratchetrelay.ui.service.UserAdminService;
import com.ratchetrelay.ui.service.UserService;
import com.ratchetrelay.ui.service.impl.EmailAddressServiceImpl;
import com.ratchetrelay.ui.service.impl.LockoutGuardServiceImpl;
import com.ratchetrelay.ui.service.impl.PasswordResetServiceImpl;
import com.ratchetrelay.ui.service.impl.RegistrationSettingServiceImpl;
import com.ratchetrelay.ui.service.impl.SignInServiceImpl;
import com.ratchetrelay.ui.service.impl.UnlockMethodServiceImpl;
import com.ratchetrelay.ui.service.impl.UserAdminServiceImpl;
import com.ratchetrelay.ui.service.impl.UserServiceImpl;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Users and registration. */
@Configuration(proxyBeanMethods = false)
public class UserConfiguration {

    @Bean
    RegistrationSettingService registrationSettings(
            RatchetUiConfiguration ui,
            Database database,
            SettingRepository settings,
            AuditService audit,
            LoginMethodService loginMethods,
            MailSettingService mail) {
        return new RegistrationSettingServiceImpl(
                ui, database, settings, audit, loginMethods, mail);
    }

    /** bcrypt, with the encoder's id stored as a prefix, so a later default rehashes at sign-in. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    SignInService signIns(
            Database database,
            UserRepository users,
            InstallRepository installs,
            RegistrationSettingService registration,
            PasswordEncoder encoder,
            AuditService audit,
            Clock clock) {
        return new SignInServiceImpl(
                database, users, installs, registration, encoder, audit, clock);
    }

    @Bean
    EmailAddressService emailAddresses(
            Database database,
            UserRepository users,
            EmailTokenRepository tokens,
            SignInService signIns,
            Mailer mailer,
            SetupService setup,
            AuditService audit,
            Clock clock,
            SecureRandom random) {
        return new EmailAddressServiceImpl(
                database, users, tokens, signIns, mailer, setup, audit, clock, random);
    }

    @Bean
    PasswordResetService passwordResets(
            Database database,
            UserRepository users,
            EmailTokenRepository tokens,
            PasswordEncoder encoder,
            Mailer mailer,
            SetupService setup,
            AuditService audit,
            Clock clock,
            SecureRandom random,
            ApplicationEventPublisher events) {
        return new PasswordResetServiceImpl(
                database, users, tokens, encoder, mailer, setup, audit, clock, random, events);
    }

    @Bean
    EmailTokenCleanupJob emailTokenCleanup(
            EmailAddressService emails, SetupService setup, Clock clock) {
        return new EmailTokenCleanupJob(emails, setup, clock);
    }

    @Bean
    UserAdminService userAdmin(
            Database database,
            UserRepository users,
            PasswordEncoder encoder,
            AuditService audit,
            Clock clock,
            ApplicationEventPublisher events) {
        return new UserAdminServiceImpl(database, users, encoder, audit, clock, events);
    }

    @Bean
    PasskeyRelyingParty passkeyRelyingParty(
            SetupService setup,
            UnlockMethodRepository methods,
            SettingRepository settings,
            Clock clock,
            SecureRandom random) {
        return new PasskeyRelyingPartyImpl(setup, methods, settings, clock, random);
    }

    @Bean
    UnlockedKeys unlockedKeys() {
        return new UnlockedKeysImpl();
    }

    /** Registered with the servlet container by Spring Boot (an HTTP session listener). */
    @Bean
    UnlockedKeysListener unlockedKeysListener(UnlockedKeys keys) {
        return new UnlockedKeysListener(keys);
    }

    @Bean
    UnlockMethodService unlockMethods(
            Database database,
            UnlockMethodRepository methods,
            UserRepository users,
            PasskeyRelyingParty relyingParty,
            UnlockedKeys keys,
            Keyring keyring,
            PassphraseKdf kdf,
            PasswordEncoder encoder,
            AuditService audit,
            Clock clock,
            SecureRandom random,
            UserCertRepository certificates,
            ApplicationEventPublisher events) {
        return new UnlockMethodServiceImpl(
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
    PendingPasskeyCleanupJob pendingPasskeyCleanup(
            UnlockMethodService methods, SetupService setup, Clock clock) {
        return new PendingPasskeyCleanupJob(methods, setup, clock);
    }

    @Bean
    LockoutGuardService lockoutGuard(
            UserRepository users,
            UnlockMethodRepository unlockMethods,
            LoginMethodService loginMethods,
            RegistrationSettingService registration) {
        return new LockoutGuardServiceImpl(users, unlockMethods, loginMethods, registration);
    }

    @Bean
    UserService userService(UserRepository users, RegistrationSettingService registration) {
        return new UserServiceImpl(users, registration);
    }
}
