package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.auth.ExternalIdentity;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.setup.Install;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.LocalCredential;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.SignInService;
import com.ratchetrelay.ui.support.FailureLimiter;
import com.ratchetrelay.ui.support.LocalAccountRules;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * The {@link SignInService}. Making and linking users runs under one lock, each in a transaction
 * with its events.
 */
public final class SignInServiceImpl implements SignInService {

    /** Failures allowed a minute, per user name and per client address. */
    static final int FAILURES_PER_MINUTE = 5;

    private static final String SIGN_IN = "auth.sign-in";
    private static final String LOCAL = "local";
    private static final String PASSWORD_CHANGE = "user.password-change";

    private final Database database;
    private final UserRepository users;
    private final InstallRepository installs;
    private final RegistrationSettingService registration;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final Clock clock;
    private final FailureLimiter byName;
    private final FailureLimiter byClient;
    private final ReentrantLock lock = new ReentrantLock();
    private volatile String dummyHash;

    /**
     * @param database the database
     * @param users the users
     * @param installs the install row (the first account's claim)
     * @param registration open or approval, the allowed domains
     * @param encoder the password encoder
     * @param audit the audit log
     * @param clock the clock
     */
    public SignInServiceImpl(
            Database database,
            UserRepository users,
            InstallRepository installs,
            RegistrationSettingService registration,
            PasswordEncoder encoder,
            AuditService audit,
            Clock clock) {
        this.database = database;
        this.users = users;
        this.installs = installs;
        this.registration = registration;
        this.encoder = encoder;
        this.audit = audit;
        this.clock = clock;
        this.byName = new FailureLimiter(clock, FAILURES_PER_MINUTE, Duration.ofMinutes(1));
        this.byClient = new FailureLimiter(clock, FAILURES_PER_MINUTE, Duration.ofMinutes(1));
    }

    @Override
    public AppUser external(ExternalIdentity identity, SignInMode mode) {
        Registration rules = registration.current();
        AllowedDomains domains = rules.allowedDomains();

        if (!domains.allowsAny()) {
            if (!identity.emailVerified()) {
                throw refuse(
                        identity,
                        null,
                        SignInRefusedException.Reason.EMAIL_NOT_VERIFIED,
                        "only a verified e-mail address may sign in here, and the provider gave none");
            }

            if (!domains.admits(identity.email().orElseThrow())) {
                throw refuse(
                        identity,
                        null,
                        SignInRefusedException.Reason.DOMAIN,
                        "the e-mail address's domain may not sign in here");
            }
        }

        try {
            try {
                return locked(
                        () -> database.inTransaction(() -> externalLocked(identity, mode, rules)));
            } catch (DuplicateKeyException e) {
                // Another instance made the same login or e-mail just now: what it made is there to
                // find.
                return locked(
                        () -> database.inTransaction(() -> externalLocked(identity, mode, rules)));
            }
        } catch (SignInRefusedException e) {
            // Refused inside the transaction, which rolled back: the event is recorded after it.
            throw refuse(identity, e.userId().orElse(null), e.reason(), e.getMessage());
        }
    }

    private AppUser externalLocked(ExternalIdentity identity, SignInMode mode, Registration rules) {
        Instant now = clock.instant();
        Optional<AppUser> known = users.findByLogin(identity.provider(), identity.subject());

        if (known.isPresent()) {
            AppUser user = requireNotDisabled(known.get(), identity);
            users.loginUsed(identity.provider(), identity.subject(), now);
            Profile profile = updateProfile(user, identity);
            return signedIn(profile.user, identity.method(), now, profile.emailTaken);
        }

        // A confirmed address of a local account counts as verified but never links: local accounts
        // stay apart.
        Optional<AppUser> holder =
                identity.emailVerified()
                        ? users.findByVerifiedEmail(identity.email().orElseThrow())
                                .filter(u -> users.localUserName(u.id()).isEmpty())
                        : Optional.empty();

        if (holder.isPresent()) {
            AppUser user = requireNotDisabled(holder.get(), identity);
            users.addLogin(
                    user.id(), identity.method(), identity.provider(), identity.subject(), now);
            audit.record(
                    AuditEvent.builder("user.login-linked", AuditOutcome.OK)
                            .userId(user.id())
                            .target(Long.toString(user.id()))
                            .detail("method", identity.method())
                            .detail("by", "verified-email")
                            .build());
            Profile profile = updateProfile(user, identity);
            return signedIn(profile.user, identity.method(), now, profile.emailTaken);
        }

        UserState state = newUserState(mode, rules);
        String name =
                LocalAccountRules.displayName(
                        identity.displayName().orElse(null),
                        identity.email().orElse(identity.subject()));
        String email = identity.email().orElse(null);
        boolean taken = email != null && !mayHold(null, email, identity.emailVerified());
        AppUser user =
                users.create(name, taken ? null : email, identity.emailVerified(), state, now);
        users.addLogin(user.id(), identity.method(), identity.provider(), identity.subject(), now);
        registered(user, identity.method(), mode);
        return signedIn(user, identity.method(), now, taken);
    }

    @Override
    public AppUser registerLocal(
            String userName, String password, String displayName, SignInMode mode) {
        String name;

        try {
            name = LocalAccountRules.userName(userName);
            LocalAccountRules.password(password, name);
        } catch (IllegalArgumentException e) {
            throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
        }

        String shown = LocalAccountRules.displayName(displayName, userName.strip());
        String hash = encoder.encode(password);
        Registration rules = registration.current();

        try {
            return locked(() ->
                    database.inTransaction(() -> {
                        if (users.findCredential(name).isPresent()) {
                            throw taken();
                        }

                        UserState state = newUserState(mode, rules);
                        Instant now = clock.instant();
                        AppUser user = users.create(shown, null, false, state, now);
                        users.addCredential(user.id(), name, hash, now);
                        registered(user, LOCAL, mode);
                        return signedIn(user, LOCAL, now, false);
                    }));
        } catch (DuplicateKeyException e) {
            throw taken();
        } catch (SignInRefusedException e) {
            audit.record(
                    AuditEvent.builder(SIGN_IN, AuditOutcome.DENIED)
                            .target(LOCAL)
                            .error(e.getMessage())
                            .detail("reason", e.reason().id())
                            .build());
            throw e;
        }
    }

    @Override
    public AppUser local(String userName, String password, String client) {
        String key = userName == null ? "" : userName.strip().toLowerCase(Locale.ROOT);

        if (key.length() > 64) {
            key = key.substring(0, 64);
        }

        if (!byName.allowed(key) || !byClient.allowed(client)) {
            audit.record(
                    AuditEvent.builder(SIGN_IN, AuditOutcome.DENIED)
                            .target(LOCAL)
                            .client(client)
                            .error("too many failed sign-ins; wait a minute")
                            .build());
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.LIMITED,
                    "too many failed sign-ins; wait a minute");
        }

        Optional<LocalCredential> credential =
                LocalAccountRules.userNameIfValid(userName).flatMap(users::findCredential);
        boolean matches =
                password != null
                        && LocalAccountRules.fits(password)
                        && encoder.matches(
                                password,
                                credential
                                        .map(LocalCredential::passwordHash)
                                        .orElseGet(this::dummyHash));

        if (credential.isEmpty() || !matches) {
            byName.failed(key);
            byClient.failed(client);
            audit.record(
                    AuditEvent.builder(SIGN_IN, AuditOutcome.FAILED)
                            .userId(credential.map(LocalCredential::userId).orElse(null))
                            .target(LOCAL)
                            .client(client)
                            .error(credential.isEmpty() ? "unknown user name" : "wrong password")
                            .build());
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.WRONG_CREDENTIALS, "wrong user name or password");
        }

        LocalCredential found = credential.get();
        AppUser user = users.find(found.userId()).orElseThrow();

        if (user.state() == UserState.DISABLED) {
            audit.record(
                    AuditEvent.builder(SIGN_IN, AuditOutcome.DENIED)
                            .userId(user.id())
                            .target(LOCAL)
                            .client(client)
                            .error("the user is disabled")
                            .build());
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.DISABLED, "this account is disabled");
        }

        return database.inTransaction(() -> {
            Instant now = clock.instant();

            if (encoder.upgradeEncoding(found.passwordHash())) {
                users.setPasswordHash(user.id(), encoder.encode(password), now);
            }

            return signedIn(user, LOCAL, now, false);
        });
    }

    private UserState newUserState(SignInMode mode, Registration rules) {
        if (mode == SignInMode.FIRST_ACCOUNT) {
            if (installs.find().flatMap(Install::firstUserId).isPresent()) {
                throw firstAccountExists();
            }

            return UserState.ACTIVE;
        }

        return rules.mode().orElse(RegistrationMode.APPROVAL) == RegistrationMode.OPEN
                ? UserState.ACTIVE
                : UserState.PENDING;
    }

    private void registered(AppUser user, String method, SignInMode mode) {
        // The claim holds across instances: another instance's first account may have won since
        // the check above; this transaction then rolls back.
        if (mode == SignInMode.FIRST_ACCOUNT && !installs.claimFirstUser(user.id())) {
            throw firstAccountExists();
        }

        audit.record(
                AuditEvent.builder("user.register", AuditOutcome.OK)
                        .userId(user.id())
                        .target(Long.toString(user.id()))
                        .detail("method", method)
                        .detail("state", user.state().id())
                        .build());

        if (mode == SignInMode.FIRST_ACCOUNT) {
            audit.record(
                    AuditEvent.builder("setup.first-account", AuditOutcome.OK)
                            .userId(user.id())
                            .target(Long.toString(user.id()))
                            .detail("method", method)
                            .build());
        }
    }

    @Override
    public void checkPassword(long userId, String password, String client, String action) {
        verifyCurrent(userId, password, client, action);
    }

    /** Checks the current password; returns the credential. */
    private LocalCredential verifyCurrent(
            long userId, String currentPassword, String client, String action) {
        String userName =
                users.localUserName(userId)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NO_LOCAL_ACCOUNT,
                                        "this account has no password: it signs in through a login method"));

        if (!byName.allowed(userName) || !byClient.allowed(client)) {
            audit.record(
                    AuditEvent.builder(action, AuditOutcome.DENIED)
                            .userId(userId)
                            .target(Long.toString(userId))
                            .client(client)
                            .error("too many wrong passwords; wait a minute")
                            .build());
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.LIMITED,
                    "too many wrong passwords; wait a minute");
        }

        LocalCredential credential = users.findCredential(userName).orElseThrow();
        boolean matches =
                currentPassword != null
                        && LocalAccountRules.fits(currentPassword)
                        && encoder.matches(currentPassword, credential.passwordHash());

        if (!matches) {
            byName.failed(userName);
            byClient.failed(client);
            audit.record(
                    AuditEvent.builder(action, AuditOutcome.FAILED)
                            .userId(userId)
                            .target(Long.toString(userId))
                            .client(client)
                            .error("wrong current password")
                            .build());
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.WRONG_CREDENTIALS,
                    "the current password is wrong");
        }

        return credential;
    }

    @Override
    public void changePassword(
            long userId, String currentPassword, String newPassword, String client) {
        LocalCredential credential =
                verifyCurrent(userId, currentPassword, client, PASSWORD_CHANGE);
        String userName = credential.userName();

        try {
            LocalAccountRules.password(newPassword, userName);
        } catch (IllegalArgumentException e) {
            throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
        }

        if (encoder.matches(newPassword, credential.passwordHash())) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "the new password is the current one");
        }

        String hash = encoder.encode(newPassword);
        database.inTransaction(() -> {
            users.setPassword(userId, hash, false, clock.instant());
            users.bumpSessionVersion(userId);
            audit.record(
                    AuditEvent.builder(PASSWORD_CHANGE, AuditOutcome.OK)
                            .userId(userId)
                            .target(Long.toString(userId))
                            .client(client)
                            .detail("was-set-by-admin", credential.mustChange() ? "true" : null)
                            .build());
            return null;
        });
    }

    @Override
    public AppUser passkey(long userId, long passkeyId, String client) {
        AppUser user =
                users.find(userId)
                        .orElseThrow(() ->
                                new SignInRefusedException(
                                        SignInRefusedException.Reason.WRONG_CREDENTIALS,
                                        "the passkey was not accepted"));

        if (user.state() == UserState.DISABLED) {
            audit.record(
                    AuditEvent.builder(SIGN_IN, AuditOutcome.DENIED)
                            .userId(user.id())
                            .target("passkey")
                            .client(client)
                            .error("the user is disabled")
                            .detail("passkey", Long.toString(passkeyId))
                            .build());
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.DISABLED, "this account is disabled");
        }

        return database.inTransaction(() -> {
            Instant now = clock.instant();
            users.signedIn(user.id(), now);
            audit.record(
                    AuditEvent.builder(SIGN_IN, AuditOutcome.OK)
                            .userId(user.id())
                            .target("passkey")
                            .client(client)
                            .detail("passkey", Long.toString(passkeyId))
                            .detail(
                                    "state",
                                    user.state() == UserState.ACTIVE ? null : user.state().id())
                            .build());
            return users.find(user.id()).orElseThrow();
        });
    }

    private AppUser signedIn(AppUser user, String method, Instant now, boolean emailTaken) {
        users.signedIn(user.id(), now);
        audit.record(
                AuditEvent.builder(SIGN_IN, AuditOutcome.OK)
                        .userId(user.id())
                        .target(method)
                        .detail(
                                "state",
                                user.state() == UserState.ACTIVE ? null : user.state().id())
                        .detail("email-taken", emailTaken ? "true" : null)
                        .build());
        return users.find(user.id()).orElseThrow();
    }

    /**
     * Display name and e-mail from the provider. A verified address replaces the stored one unless
     * another user holds it verified (it takes the address from an unverified holder); an
     * unverified one replaces only an unverified one, and only when nobody else holds it (a
     * verified address is not lost to a method that does not vouch for it).
     */
    private Profile updateProfile(AppUser user, ExternalIdentity identity) {
        String name =
                LocalAccountRules.displayName(
                        identity.displayName().orElse(null), user.displayName());
        String email = user.email().orElse(null);
        boolean verified = user.emailVerified();
        boolean taken = false;
        Optional<String> given = identity.email();

        if (given.isPresent() && identity.emailVerified()) {
            if (!given.get().equals(email) || !verified) {
                if (mayHold(user.id(), given.get(), true)) {
                    email = given.get();
                    verified = true;
                } else {
                    taken = true;
                }
            }
        } else if (given.isPresent() && !verified && !given.get().equals(email)) {
            if (mayHold(user.id(), given.get(), false)) {
                email = given.get();
            } else {
                taken = true;
            }
        }

        if (!name.equals(user.displayName())
                || !Objects.equals(email, user.email().orElse(null))
                || verified != user.emailVerified()) {
            users.updateProfile(user.id(), name, email, verified);
            return new Profile(users.find(user.id()).orElseThrow(), taken);
        }

        return new Profile(user, taken);
    }

    /**
     * Whether a user may hold an address (one user per address). A verified claim takes the address
     * from an unverified holder, audited as {@code user.email-released} on that holder.
     *
     * @param userId the user, or null for one about to be made
     * @param email the address, stored form
     * @param verified whether the claim is verified
     * @return true when the user may store it
     */
    private boolean mayHold(Long userId, String email, boolean verified) {
        Optional<AppUser> holder = users.findByEmail(email);

        if (holder.isEmpty() || (userId != null && holder.get().id() == userId)) {
            return true;
        }

        AppUser other = holder.get();

        if (verified && !other.emailVerified()) {
            users.updateProfile(other.id(), other.displayName(), null, false);
            audit.record(
                    AuditEvent.builder("user.email-released", AuditOutcome.OK)
                            .userId(other.id())
                            .target(Long.toString(other.id()))
                            .detail("reason", "verified-elsewhere")
                            .build());
            return true;
        }

        return false;
    }

    private AppUser requireNotDisabled(AppUser user, ExternalIdentity identity) {
        if (user.state() == UserState.DISABLED) {
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.DISABLED, "this account is disabled", user.id());
        }

        return user;
    }

    private SignInRefusedException refuse(
            ExternalIdentity identity,
            Long userId,
            SignInRefusedException.Reason reason,
            String message) {
        audit.record(
                AuditEvent.builder(SIGN_IN, AuditOutcome.DENIED)
                        .userId(userId)
                        .target(identity.method())
                        .error(message)
                        .detail("reason", reason.id())
                        .detail(
                                "email-domain",
                                identity.email().flatMap(AllowedDomains::domainOf).orElse(null))
                        .detail(
                                "email-verified",
                                identity.email().isPresent()
                                        ? Boolean.toString(identity.emailVerified())
                                        : null)
                        .build());
        return new SignInRefusedException(reason, message);
    }

    private <T> T locked(Supplier<T> work) {
        lock.lock();

        try {
            return work.get();
        } finally {
            lock.unlock();
        }
    }

    /** A hash checked when the user name is unknown, so both answers take as long. */
    private String dummyHash() {
        String h = dummyHash;

        if (h == null) {
            h = encoder.encode("not a password of any account");
            dummyHash = h;
        }

        return h;
    }

    /**
     * A user after a profile update, and whether the provider's address was left out as another
     * user's.
     */
    private static final class Profile {

        private final AppUser user;
        private final boolean emailTaken;

        private Profile(AppUser user, boolean emailTaken) {
            this.user = user;
            this.emailTaken = emailTaken;
        }
    }

    private static SignInRefusedException firstAccountExists() {
        return new SignInRefusedException(
                SignInRefusedException.Reason.SETUP,
                "setup is not finished: the first account exists, others come after setup");
    }

    private static RefusedException taken() {
        return new RefusedException(RefusedException.Reason.EXISTS, "this user name is taken");
    }
}
