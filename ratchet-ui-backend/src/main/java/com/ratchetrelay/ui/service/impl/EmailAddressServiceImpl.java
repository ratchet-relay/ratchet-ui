package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.mail.MailTexts;
import com.ratchetrelay.ui.mail.Mailer;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.EmailToken;
import com.ratchetrelay.ui.model.user.EmailTokenPurpose;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.EmailTokenRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.EmailAddressService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.SignInService;
import com.ratchetrelay.ui.support.FailureLimiter;
import com.ratchetrelay.ui.support.LinkTokens;
import com.ratchetrelay.ui.support.LocalAccountRules;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;

/** The {@link EmailAddressService}. */
public final class EmailAddressServiceImpl implements EmailAddressService {

    private static final Duration LIFETIME = Duration.ofHours(MailTexts.CONFIRM_HOURS);
    private static final String CHANGE = "user.email-change";

    private final Database database;
    private final UserRepository users;
    private final EmailTokenRepository tokens;
    private final SignInService signIns;
    private final Mailer mailer;
    private final SetupService setup;
    private final AuditService audit;
    private final Clock clock;
    private final SecureRandom random;
    private final FailureLimiter badTokens;

    /**
     * @param database the database
     * @param users the users
     * @param tokens the links sent
     * @param signIns checks current passwords
     * @param mailer sends the mails
     * @param setup the public URL
     * @param audit the audit log
     * @param clock the clock
     * @param random the source of tokens
     */
    public EmailAddressServiceImpl(
            Database database,
            UserRepository users,
            EmailTokenRepository tokens,
            SignInService signIns,
            Mailer mailer,
            SetupService setup,
            AuditService audit,
            Clock clock,
            SecureRandom random) {
        this.database = database;
        this.users = users;
        this.tokens = tokens;
        this.signIns = signIns;
        this.mailer = mailer;
        this.setup = setup;
        this.audit = audit;
        this.clock = clock;
        this.random = random;
        this.badTokens = new FailureLimiter(clock, 5, Duration.ofMinutes(1));
    }

    @Override
    public Optional<String> forNewAccount(String email) {
        boolean on = mailer.isOn();

        if (email == null || email.isBlank()) {
            if (on) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID,
                        "email is needed: password resets go to it");
            }

            return Optional.empty();
        }

        if (!on) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "mail is off: leave email out");
        }

        String address = address(email);
        requireFree(address, null);
        return Optional.of(address);
    }

    @Override
    public void sendConfirmation(long userId, String email) {
        String userName =
                users.localUserName(userId)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NO_LOCAL_ACCOUNT,
                                        "only local accounts give an e-mail address"));
        String token = LinkTokens.newToken(random);
        Instant now = clock.instant();
        database.inTransaction(() -> {
            tokens.replace(
                    userId,
                    EmailTokenPurpose.CONFIRM,
                    LinkTokens.hash(token),
                    email,
                    now,
                    now.plus(LIFETIME));
            audit.record(
                    AuditEvent.builder("user.email-confirm-sent", AuditOutcome.OK)
                            .userId(userId)
                            .target(Long.toString(userId))
                            .detail("email-domain", AllowedDomains.domainOf(email).orElse(null))
                            .build());
            return null;
        });
        mailer.queue(MailTexts.confirmEmail(publicUrl(), userId, userName, email, token));
    }

    @Override
    public String change(long userId, String email, String currentPassword, String client) {
        if (!mailer.isOn()) {
            throw new RefusedException(RefusedException.Reason.NOT_AVAILABLE, "mail is off");
        }

        signIns.checkPassword(userId, currentPassword, client, CHANGE);
        String address = address(email);
        AppUser user = users.find(userId).orElseThrow();

        if (user.emailVerified() && user.email().filter(address::equals).isPresent()) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "this is the account's address already");
        }

        requireFree(address, userId);
        sendConfirmation(userId, address);
        return address;
    }

    @Override
    public void confirm(String token, String client) {
        if (!badTokens.allowed(client)) {
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.LIMITED, "too many bad links; wait a minute");
        }

        Instant now = clock.instant();
        Optional<EmailToken> found =
                tokens.find(LinkTokens.hash(token), EmailTokenPurpose.CONFIRM, now);
        Optional<AppUser> user =
                found.flatMap(t -> users.find(t.userId()))
                        .filter(u -> u.state() != UserState.DISABLED);
        Optional<String> userName = user.flatMap(u -> users.localUserName(u.id()));

        if (found.isEmpty() || userName.isEmpty()) {
            badTokens.failed(client);
            audit.record(
                    AuditEvent.builder("user.email-confirm", AuditOutcome.FAILED)
                            .userId(found.map(EmailToken::userId).orElse(null))
                            .client(client)
                            .error("unknown, used or expired link")
                            .detail("reason", RefusedException.Reason.TOKEN_INVALID.id())
                            .build());
            throw tokenInvalid();
        }

        EmailToken t = found.get();
        AppUser u = user.get();
        Optional<String> old;

        try {
            old =
                    database.inTransaction(() -> {
                        if (!tokens.delete(t.id())) {
                            throw tokenInvalid();
                        }

                        Optional<AppUser> holder =
                                users.findByEmail(t.email()).filter(h -> h.id() != u.id());

                        if (holder.isPresent()) {
                            AppUser other = holder.get();

                            if (other.emailVerified()) {
                                throw new RefusedException(
                                        RefusedException.Reason.EMAIL_TAKEN,
                                        "another account holds this address now");
                            }

                            users.updateProfile(other.id(), other.displayName(), null, false);
                            audit.record(
                                    AuditEvent.builder("user.email-released", AuditOutcome.OK)
                                            .userId(other.id())
                                            .target(Long.toString(other.id()))
                                            .detail("reason", "confirmed-elsewhere")
                                            .build());
                        }

                        Optional<String> before = u.email().filter(e -> !e.equals(t.email()));
                        users.updateProfile(u.id(), u.displayName(), t.email(), true);
                        audit.record(
                                AuditEvent.builder("user.email-confirmed", AuditOutcome.OK)
                                        .userId(u.id())
                                        .target(Long.toString(u.id()))
                                        .client(client)
                                        .detail(
                                                "email-domain",
                                                AllowedDomains.domainOf(t.email()).orElse(null))
                                        .detail("replaced", Boolean.toString(before.isPresent()))
                                        .build());
                        return before;
                    });
        } catch (DuplicateKeyException e) {
            throw new RefusedException(
                    RefusedException.Reason.EMAIL_TAKEN, "another account holds this address now");
        } catch (RefusedException e) {
            audit.record(
                    AuditEvent.builder("user.email-confirm", AuditOutcome.FAILED)
                            .userId(u.id())
                            .target(Long.toString(u.id()))
                            .client(client)
                            .error(e.getMessage())
                            .detail("reason", e.reason().id())
                            .build());
            throw e;
        }

        if (old.isPresent()) {
            mailer.queue(MailTexts.emailChanged(publicUrl(), u.id(), userName.get(), old.get()));
        }
    }

    @Override
    public Optional<String> pending(long userId) {
        return tokens.latest(userId, EmailTokenPurpose.CONFIRM, clock.instant())
                .map(EmailToken::email);
    }

    private static String address(String email) {
        return LocalAccountRules.mailAddress(email)
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.INVALID,
                                "email is not an address, such as alice@example.com"));
    }

    /**
     * Refuses an address that another user holds verified (an unverified holder gives it up at
     * confirmation).
     */
    private void requireFree(String address, Long userId) {
        Optional<AppUser> holder = users.findByEmail(address);

        if (holder.isPresent()
                && holder.get().emailVerified()
                && (userId == null || holder.get().id() != userId)) {
            throw new RefusedException(
                    RefusedException.Reason.EMAIL_TAKEN, "another account holds this address");
        }
    }

    private String publicUrl() {
        return setup.publicUrl().map(PublicUrl::value).orElseThrow();
    }

    private static RefusedException tokenInvalid() {
        return new RefusedException(
                RefusedException.Reason.TOKEN_INVALID,
                "this link does not work: it was used, replaced or is too old");
    }

    @Override
    public int deleteExpiredLinks(Instant now) {
        return tokens.deleteExpired(now);
    }
}
