package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.exception.SmtpFailedException;
import com.ratchetrelay.ui.mail.MailTexts;
import com.ratchetrelay.ui.mail.SmtpClient;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.mail.SmtpSettings;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.MailSettingService;
import com.ratchetrelay.ui.service.MailSetupService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.support.FailureLimiter;
import com.ratchetrelay.ui.support.LocalAccountRules;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/** The {@link MailSetupService}. */
public final class MailSetupServiceImpl implements MailSetupService {

    /** Wrong codes before a check ends. */
    static final int WRONG_CODES = 5;

    private static final Duration LIFETIME = Duration.ofMinutes(MailTexts.CHECK_MINUTES);

    private final MailSettingService settings;
    private final SmtpClient smtp;
    private final SetupService setup;
    private final AuditService audit;
    private final Clock clock;
    private final SecureRandom random;
    private final RegistrationSettingService registration;
    private final FailureLimiter sends;
    private final ReentrantLock lock = new ReentrantLock();
    private Pending pending;

    public MailSetupServiceImpl(
            MailSettingService settings,
            SmtpClient smtp,
            SetupService setup,
            AuditService audit,
            Clock clock,
            SecureRandom random,
            RegistrationSettingService registration) {
        this.settings = settings;
        this.registration = registration;
        this.smtp = smtp;
        this.setup = setup;
        this.audit = audit;
        this.clock = clock;
        this.random = random;
        this.sends = new FailureLimiter(clock, 5, Duration.ofMinutes(1));
    }

    @Override
    public Instant start(SmtpSettings smtpSettings, String to, String owner, String client) {
        requireNotPreset();
        String address =
                LocalAccountRules.mailAddress(to)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.INVALID,
                                        "testTo is needed: the address the check code goes to"));

        if (!sends.allowed(client)) {
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.LIMITED, "too many check mails; wait a minute");
        }

        sends.failed(client);
        String code = code();
        String publicUrl = setup.publicUrl().map(PublicUrl::value).orElse("(no public URL yet)");

        try {
            smtp.send(smtpSettings, MailTexts.smtpCheck(publicUrl, address, code));
        } catch (SmtpFailedException e) {
            audit.record(
                    AuditEvent.builder("smtp.check", AuditOutcome.FAILED)
                            .target("smtp")
                            .error(e.getMessage())
                            .detail("host", smtpSettings.host())
                            .detail("to-domain", AllowedDomains.domainOf(address).orElse(null))
                            .detail("smtp-code", e.code().orElse(null))
                            .build());
            throw e;
        }

        Instant expires = clock.instant().plus(LIFETIME);
        lock.lock();

        try {
            pending = new Pending(smtpSettings, address, hash(code), expires, owner);
        } finally {
            lock.unlock();
        }

        audit.record(
                AuditEvent.builder("smtp.check", AuditOutcome.OK)
                        .target("smtp")
                        .detail("host", smtpSettings.host())
                        .detail("to-domain", AllowedDomains.domainOf(address).orElse(null))
                        .build());
        return expires;
    }

    @Override
    public void confirm(String code, String owner) {
        requireNotPreset();
        SmtpSettings confirmed;
        lock.lock();

        try {
            Pending p = pending;

            if (p == null || !p.owner.equals(owner) || !clock.instant().isBefore(p.expires)) {
                if (p != null && p.owner.equals(owner)) {
                    pending = null;
                }

                throw new RefusedException(
                        RefusedException.Reason.STATE,
                        "no mail check waits: save the settings to get a code");
            }

            String typed = code == null ? "" : code.replaceAll("[\\s-]", "");

            if (!MessageDigest.isEqual(p.codeHash, hash(typed))) {
                p.wrong++;
                boolean over = p.wrong >= WRONG_CODES;

                if (over) {
                    pending = null;
                }

                audit.record(
                        AuditEvent.builder("smtp.check-confirm", AuditOutcome.FAILED)
                                .target("smtp")
                                .error("wrong code")
                                .detail("ended", over ? "true" : null)
                                .build());
                throw new RefusedException(
                        RefusedException.Reason.CODE_WRONG,
                        over
                                ? "wrong code, five times: save the settings again for a new code"
                                : "wrong code");
            }

            confirmed = p.settings;
            pending = null;
        } finally {
            lock.unlock();
        }

        settings.save(confirmed);
    }

    @Override
    public void turnOff() {
        if (registration.current().localEmailVerification()) {
            throw new RefusedException(
                    RefusedException.Reason.STATE,
                    "local accounts must confirm their e-mail address, which needs mail: turn"
                            + " that off first");
        }

        lock.lock();

        try {
            pending = null;
        } finally {
            lock.unlock();
        }

        settings.turnOff();
    }

    @Override
    public Optional<String> pendingTo(String owner) {
        lock.lock();

        try {
            Pending p = pending;
            return p != null && p.owner.equals(owner) && clock.instant().isBefore(p.expires)
                    ? Optional.of(p.to)
                    : Optional.empty();
        } finally {
            lock.unlock();
        }
    }

    private void requireNotPreset() {
        if (settings.isPreset()) {
            throw new RefusedException(
                    RefusedException.Reason.PRESET,
                    "set by " + MailSettingServiceImpl.PREFIX + ".*");
        }
    }

    /** Eight digits, shown as {@code 1234-5678}; dashes and spaces are ignored when typed back. */
    private String code() {
        return String.format("%08d", random.nextInt(100_000_000));
    }

    private static byte[] hash(String code) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(code.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A check waiting for its code. Changed only under the lock. */
    private static final class Pending {

        private final SmtpSettings settings;
        private final String to;
        private final byte[] codeHash;
        private final Instant expires;
        private final String owner;
        private int wrong;

        private Pending(
                SmtpSettings settings, String to, byte[] codeHash, Instant expires, String owner) {
            this.settings = settings;
            this.to = to;
            this.codeHash = codeHash;
            this.expires = expires;
            this.owner = owner;
        }
    }
}
