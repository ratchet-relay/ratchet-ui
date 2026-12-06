package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.UnlockedKeys;
import com.ratchetrelay.ui.crypto.KdfParameters;
import com.ratchetrelay.ui.crypto.KeyWrap;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.crypto.PassphraseKdf;
import com.ratchetrelay.ui.event.SessionLockedEvent;
import com.ratchetrelay.ui.event.SessionUnlockedEvent;
import com.ratchetrelay.ui.exception.CryptoException;
import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.PasskeyException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.unlock.Passkey;
import com.ratchetrelay.ui.model.unlock.PasskeyState;
import com.ratchetrelay.ui.model.unlock.UnlockPassphrase;
import com.ratchetrelay.ui.model.unlock.UnlockState;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.LocalCredential;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.security.PasskeyCeremony;
import com.ratchetrelay.ui.security.PasskeyRelyingParty;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import com.ratchetrelay.ui.support.FailureLimiter;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;

/**
 * The {@link UnlockMethodService}: data keys wrapped per passkey and passphrase (see {@link
 * KeyWrap}).
 */
public final class UnlockMethodServiceImpl implements UnlockMethodService {

    private static final String PASSKEY_REGISTER = "passkey.register";
    private static final String PASSKEY_DELETE = "passkey.delete";
    private static final String PASSPHRASE_SET = "passphrase.set";
    private static final String PASSPHRASE_DELETE = "passphrase.delete";
    private static final String UNLOCK = "session.unlock";
    private static final String LOCK = "session.lock";
    private static final String SIGN_IN = "auth.sign-in";
    private static final String PASSKEY = "passkey";
    private static final String PASSPHRASE = "passphrase";
    private static final int SALT_BYTES = 16;
    private static final int PASSPHRASE_MIN = 12;
    private static final int PASSPHRASE_MAX = 200;
    private static final int LABEL_MAX = 100;

    private final Database database;
    private final UnlockMethodRepository methods;
    private final UserRepository users;
    private final PasskeyRelyingParty relyingParty;
    private final UnlockedKeys unlocked;
    private final Keyring keyring;
    private final PassphraseKdf kdf;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final Clock clock;
    private final SecureRandom random;
    private final FailureLimiter unlockByUser;
    private final FailureLimiter unlockByClient;
    private final FailureLimiter signInByClient;
    private final UserCertRepository certificates;
    private final ApplicationEventPublisher events;

    /**
     * @param database the database (transactions)
     * @param methods the stored passkeys and passphrases
     * @param users the users (names, local passwords)
     * @param relyingParty the WebAuthn checks
     * @param unlocked the unlocked sessions
     * @param keyring the master key (the second layer of every wrapped key)
     * @param kdf the passphrase KDF
     * @param encoder the password encoder (a passphrase must not be the sign-in password)
     * @param audit the audit log
     * @param clock the clock
     * @param random the source of keys, salts and nonces
     * @param certificates the users' certificates (a stored private key keeps the last unlock
     *     method)
     * @param events publishes {@link SessionLockedEvent} and {@link SessionUnlockedEvent}
     */
    public UnlockMethodServiceImpl(
            Database database,
            UnlockMethodRepository methods,
            UserRepository users,
            PasskeyRelyingParty relyingParty,
            UnlockedKeys unlocked,
            Keyring keyring,
            PassphraseKdf kdf,
            PasswordEncoder encoder,
            AuditService audit,
            Clock clock,
            SecureRandom random,
            UserCertRepository certificates,
            ApplicationEventPublisher events) {
        this.database = database;
        this.methods = methods;
        this.users = users;
        this.relyingParty = relyingParty;
        this.unlocked = unlocked;
        this.keyring = keyring;
        this.kdf = kdf;
        this.encoder = encoder;
        this.audit = audit;
        this.clock = clock;
        this.random = random;
        this.unlockByUser = new FailureLimiter(clock, 5, Duration.ofMinutes(1));
        this.unlockByClient = new FailureLimiter(clock, 5, Duration.ofMinutes(1));
        this.signInByClient = new FailureLimiter(clock, 5, Duration.ofMinutes(1));
        this.certificates = certificates;
        this.events = events;
    }

    @Override
    public UnlockState state(long userId, String sessionId) {
        int passkeys = 0;

        for (Passkey p : methods.passkeys(userId)) {
            if (p.unlocks()) {
                passkeys++;
            }
        }

        boolean passphrase = methods.passphrase(userId).isPresent();
        return new UnlockState(
                sessionId != null && unlocked.isUnlocked(sessionId, userId), passkeys, passphrase);
    }

    @Override
    public List<Passkey> passkeys(long userId) {
        List<Passkey> out = new ArrayList<>();

        for (Passkey p : methods.passkeys(userId)) {
            if (p.state() == PasskeyState.READY) {
                out.add(p);
            }
        }

        return out;
    }

    @Override
    public PasskeyCeremony enrollOptions(long userId, String sessionId, String label) {
        String l = label == null ? "" : label.strip();

        if (l.isEmpty() || l.length() > LABEL_MAX) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "a label of 1 to 100 characters is needed");
        }

        requireUnlockedIfHasMethod(userId, sessionId);
        AppUser user = users.find(userId).orElseThrow();
        String name = users.localUserName(userId).or(user::email).orElse(user.displayName());
        return relyingParty.creation(userId, name, user.displayName(), methods.passkeys(userId), l);
    }

    @Override
    public PasskeyCeremony register(long userId, PasskeyCeremony creation, JsonNode credential) {
        Passkey p;

        try {
            p = relyingParty.register(creation, credential);
        } catch (PasskeyException e) {
            audit.record(
                    AuditEvent.builder(PASSKEY_REGISTER, AuditOutcome.FAILED)
                            .userId(userId)
                            .error(e.getMessage())
                            .detail("reason", RefusedException.Reason.WEBAUTHN_FAILED.id())
                            .build());
            throw new RefusedException(RefusedException.Reason.WEBAUTHN_FAILED, e.getMessage());
        }

        if (p.userId() != userId) {
            throw new RefusedException(
                    RefusedException.Reason.WEBAUTHN_FAILED, "the passkey is not this user's");
        }

        return relyingParty.request(PasskeyCeremony.Kind.ENROLL_PRF, List.of(p), p.id());
    }

    @Override
    public Passkey finishEnrollment(
            long userId,
            String sessionId,
            PasskeyCeremony request,
            JsonNode credential,
            byte[] prf,
            String client) {
        try {
            long id = request.passkeyId().orElseThrow();
            Passkey p = verifyOwn(userId, request, credential, PASSKEY_REGISTER, client);

            if (p.id() != id || p.state() != PasskeyState.PENDING) {
                throw new RefusedException(
                        RefusedException.Reason.WEBAUTHN_FAILED,
                        "the answer is not from the passkey being enrolled");
            }

            if (prf == null) {
                database.inTransaction(() -> {
                    methods.makeReady(id, null);
                    audit.record(
                            AuditEvent.builder(PASSKEY_REGISTER, AuditOutcome.OK)
                                    .userId(userId)
                                    .target(Long.toString(id))
                                    .client(client)
                                    .detail("label", p.label())
                                    .detail("unlocks", "false")
                                    .detail("backup-eligible", Boolean.toString(p.backupEligible()))
                                    .build());
                    return null;
                });
                return methods.passkey(id).orElseThrow();
            }

            byte[] dataKey = dataKeyForNewMethod(userId, sessionId);

            try {
                String wrapped = wrapForPasskey(userId, id, prf, dataKey);
                database.inTransaction(() -> {
                    if (!methods.makeReady(id, wrapped)) {
                        throw new RefusedException(
                                RefusedException.Reason.STATE, "the passkey is enrolled already");
                    }

                    audit.record(
                            AuditEvent.builder(PASSKEY_REGISTER, AuditOutcome.OK)
                                    .userId(userId)
                                    .target(Long.toString(id))
                                    .client(client)
                                    .detail("label", p.label())
                                    .detail("unlocks", "true")
                                    .detail("backup-eligible", Boolean.toString(p.backupEligible()))
                                    .build());
                    return null;
                });
                unlocked.put(sessionId, userId, dataKey);
            } finally {
                KeyWrap.wipe(dataKey);
            }

            return methods.passkey(id).orElseThrow();
        } finally {
            KeyWrap.wipe(prf);
        }
    }

    @Override
    public void deletePasskey(long userId, long id) {
        Optional<Passkey> passkey =
                methods.passkeys(userId).stream().filter(p -> p.id() == id).findFirst();

        if (passkey.isPresent() && passkey.get().unlocks()) {
            refuseLastUnlockMethod(userId, PASSKEY_DELETE, Long.toString(id));
        }

        database.inTransaction(() -> {
            if (!methods.deletePasskey(id, userId)) {
                throw new RefusedException(RefusedException.Reason.NOT_FOUND, "no passkey " + id);
            }

            audit.record(
                    AuditEvent.builder(PASSKEY_DELETE, AuditOutcome.OK)
                            .userId(userId)
                            .target(Long.toString(id))
                            .build());
            return null;
        });
    }

    @Override
    public void setPassphrase(long userId, String sessionId, char[] passphrase, String client) {
        try {
            if (passphrase == null
                    || passphrase.length < PASSPHRASE_MIN
                    || passphrase.length > PASSPHRASE_MAX) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID, "a passphrase has 12 to 200 characters");
            }

            if (isSignInPassword(userId, passphrase)) {
                audit.record(
                        AuditEvent.builder(PASSPHRASE_SET, AuditOutcome.FAILED)
                                .userId(userId)
                                .client(client)
                                .detail("reason", "is-password")
                                .build());
                throw new RefusedException(
                        RefusedException.Reason.INVALID,
                        "the passphrase must not be your sign-in password");
            }

            boolean replaced = methods.passphrase(userId).isPresent();
            byte[] dataKey = dataKeyForNewMethod(userId, sessionId);
            byte[] salt = new byte[SALT_BYTES];
            random.nextBytes(salt);
            KdfParameters parameters = kdf.defaults();
            byte[] unlockKey = kdf.derive(passphrase, salt, parameters);

            try {
                String wrapped =
                        seal(
                                KeyWrap.wrap(unlockKey, dataKey, passphraseAad(userId), random),
                                passphraseContext(userId));
                Instant now = clock.instant();
                Instant created =
                        methods.passphrase(userId).map(UnlockPassphrase::createdAt).orElse(now);
                database.inTransaction(() -> {
                    methods.savePassphrase(
                            new UnlockPassphrase(
                                    userId,
                                    parameters,
                                    Base64.getUrlEncoder().withoutPadding().encodeToString(salt),
                                    wrapped,
                                    created,
                                    now));
                    audit.record(
                            AuditEvent.builder(PASSPHRASE_SET, AuditOutcome.OK)
                                    .userId(userId)
                                    .target(Long.toString(userId))
                                    .client(client)
                                    .detail("replaced", Boolean.toString(replaced))
                                    .build());
                    return null;
                });
                unlocked.put(sessionId, userId, dataKey);
            } finally {
                KeyWrap.wipe(unlockKey);
                KeyWrap.wipe(dataKey);
            }
        } finally {
            wipe(passphrase);
        }
    }

    @Override
    public void deletePassphrase(long userId) {
        if (methods.passphrase(userId).isPresent()) {
            refuseLastUnlockMethod(userId, PASSPHRASE_DELETE, Long.toString(userId));
        }

        database.inTransaction(() -> {
            if (!methods.deletePassphrase(userId)) {
                throw new RefusedException(
                        RefusedException.Reason.NOT_FOUND, "no passphrase is set");
            }

            audit.record(
                    AuditEvent.builder(PASSPHRASE_DELETE, AuditOutcome.OK)
                            .userId(userId)
                            .target(Long.toString(userId))
                            .build());
            return null;
        });
    }

    @Override
    public PasskeyCeremony unlockOptions(long userId) {
        List<Passkey> allow = new ArrayList<>();

        for (Passkey p : methods.passkeys(userId)) {
            if (p.unlocks()) {
                allow.add(p);
            }
        }

        if (allow.isEmpty()) {
            throw new RefusedException(
                    RefusedException.Reason.NO_UNLOCK_METHOD, "no passkey of yours unlocks");
        }

        return relyingParty.request(PasskeyCeremony.Kind.UNLOCK, allow, null);
    }

    @Override
    public void unlockWithPasskey(
            long userId,
            String sessionId,
            PasskeyCeremony request,
            JsonNode credential,
            byte[] prf,
            String client) {
        try {
            limit(userId, client);
            Passkey p;

            try {
                p = verifyOwn(userId, request, credential, UNLOCK, client);
            } catch (RefusedException e) {
                failed(userId, client);
                throw e;
            }

            if (!p.unlocks()) {
                failed(userId, client);
                unlockFailed(userId, client, PASSKEY, p.id(), "not-an-unlock-method");
                throw new RefusedException(
                        RefusedException.Reason.NO_UNLOCK_METHOD, "this passkey does not unlock");
            }

            if (!openWithPasskey(p, prf, sessionId)) {
                failed(userId, client);
                unlockFailed(
                        userId,
                        client,
                        PASSKEY,
                        p.id(),
                        RefusedException.Reason.UNLOCK_FAILED.id());
                throw unlockFailed();
            }

            audit.record(
                    AuditEvent.builder(UNLOCK, AuditOutcome.OK)
                            .userId(userId)
                            .target(Long.toString(userId))
                            .client(client)
                            .detail("method", PASSKEY)
                            .detail(PASSKEY, Long.toString(p.id()))
                            .build());
            events.publishEvent(new SessionUnlockedEvent(userId, sessionId));
        } finally {
            KeyWrap.wipe(prf);
        }
    }

    @Override
    public void unlockWithPassphrase(
            long userId, String sessionId, char[] passphrase, String client) {
        try {
            limit(userId, client);
            Optional<UnlockPassphrase> stored = methods.passphrase(userId);

            if (stored.isEmpty()) {
                throw new RefusedException(
                        RefusedException.Reason.NO_UNLOCK_METHOD, "no passphrase is set");
            }

            if (passphrase == null
                    || passphrase.length == 0
                    || passphrase.length > PASSPHRASE_MAX) {
                failed(userId, client);
                unlockFailed(
                        userId,
                        client,
                        PASSPHRASE,
                        null,
                        RefusedException.Reason.UNLOCK_FAILED.id());
                throw unlockFailed();
            }

            UnlockPassphrase s = stored.get();
            byte[] unlockKey =
                    kdf.derive(passphrase, Base64.getUrlDecoder().decode(s.salt()), s.parameters());
            byte[] dataKey = null;

            try {
                dataKey =
                        KeyWrap.unwrap(
                                unlockKey,
                                open(s.wrappedKey(), passphraseContext(userId)),
                                passphraseAad(userId));
                unlocked.put(sessionId, userId, dataKey);
            } catch (CryptoException e) {
                failed(userId, client);
                unlockFailed(
                        userId,
                        client,
                        PASSPHRASE,
                        null,
                        RefusedException.Reason.UNLOCK_FAILED.id());
                throw unlockFailed();
            } finally {
                KeyWrap.wipe(unlockKey);
                KeyWrap.wipe(dataKey);
            }

            audit.record(
                    AuditEvent.builder(UNLOCK, AuditOutcome.OK)
                            .userId(userId)
                            .target(Long.toString(userId))
                            .client(client)
                            .detail("method", PASSPHRASE)
                            .build());
            events.publishEvent(new SessionUnlockedEvent(userId, sessionId));
        } finally {
            wipe(passphrase);
        }
    }

    @Override
    public void lock(long userId, String sessionId) {
        unlocked.drop(sessionId);
        audit.record(
                AuditEvent.builder(LOCK, AuditOutcome.OK)
                        .userId(userId)
                        .target(Long.toString(userId))
                        .build());
        events.publishEvent(new SessionLockedEvent(sessionId));
    }

    @Override
    public void requireUnlocked(long userId, String sessionId) {
        if (!methods.hasUnlockMethod(userId)) {
            throw new RefusedException(
                    RefusedException.Reason.NO_UNLOCK_METHOD,
                    "enroll a passkey or set a passphrase first: it protects your private keys");
        }

        if (!unlocked.isUnlocked(sessionId, userId)) {
            throw locked(userId);
        }
    }

    @Override
    public PasskeyCeremony signInOptions() {
        return relyingParty.request(PasskeyCeremony.Kind.SIGN_IN, List.of(), null);
    }

    @Override
    public Passkey signIn(PasskeyCeremony request, JsonNode credential, String client) {
        if (!signInByClient.allowed(client)) {
            audit.record(
                    AuditEvent.builder(SIGN_IN, AuditOutcome.DENIED)
                            .target(PASSKEY)
                            .client(client)
                            .error("too many failed sign-ins; wait a minute")
                            .detail("reason", "limited")
                            .build());
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.LIMITED,
                    "too many failed sign-ins; wait a minute");
        }

        Passkey p;

        try {
            p = relyingParty.verify(request, credential);
        } catch (PasskeyException e) {
            signInByClient.failed(client);
            audit.record(
                    AuditEvent.builder(SIGN_IN, AuditOutcome.FAILED)
                            .target(PASSKEY)
                            .client(client)
                            .error(e.getMessage())
                            .build());
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.WRONG_CREDENTIALS,
                    "the passkey was not accepted");
        }

        if (p.state() != PasskeyState.READY) {
            signInByClient.failed(client);
            audit.record(
                    AuditEvent.builder(SIGN_IN, AuditOutcome.FAILED)
                            .userId(p.userId())
                            .target(PASSKEY)
                            .client(client)
                            .error("the passkey's enrollment is not finished")
                            .build());
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.WRONG_CREDENTIALS,
                    "the passkey was not accepted");
        }

        return p;
    }

    @Override
    public boolean unlockAtSignIn(Passkey passkey, String sessionId, byte[] prf, String client) {
        try {
            if (prf == null || !passkey.unlocks()) {
                return false;
            }

            if (!openWithPasskey(passkey, prf, sessionId)) {
                unlockFailed(
                        passkey.userId(),
                        client,
                        PASSKEY,
                        passkey.id(),
                        RefusedException.Reason.UNLOCK_FAILED.id());
                return false;
            }

            audit.record(
                    AuditEvent.builder(UNLOCK, AuditOutcome.OK)
                            .userId(passkey.userId())
                            .target(Long.toString(passkey.userId()))
                            .client(client)
                            .detail("method", PASSKEY)
                            .detail(PASSKEY, Long.toString(passkey.id()))
                            .detail("at-sign-in", "true")
                            .build());
            events.publishEvent(new SessionUnlockedEvent(passkey.userId(), sessionId));
            return true;
        } finally {
            KeyWrap.wipe(prf);
        }
    }

    /**
     * Checks an assertion and that its passkey is the user's; failures audited under the action
     * given.
     */
    private Passkey verifyOwn(
            long userId,
            PasskeyCeremony request,
            JsonNode credential,
            String action,
            String client) {
        Passkey p;

        try {
            p = relyingParty.verify(request, credential);
        } catch (PasskeyException e) {
            audit.record(
                    AuditEvent.builder(action, AuditOutcome.FAILED)
                            .userId(userId)
                            .client(client)
                            .error(e.getMessage())
                            .detail("reason", RefusedException.Reason.WEBAUTHN_FAILED.id())
                            .build());
            throw new RefusedException(RefusedException.Reason.WEBAUTHN_FAILED, e.getMessage());
        }

        if (p.userId() != userId) {
            audit.record(
                    AuditEvent.builder(action, AuditOutcome.FAILED)
                            .userId(userId)
                            .client(client)
                            .error("another user's passkey")
                            .detail("reason", RefusedException.Reason.WEBAUTHN_FAILED.id())
                            .build());
            throw new RefusedException(
                    RefusedException.Reason.WEBAUTHN_FAILED, "the passkey is not yours");
        }

        return p;
    }

    /**
     * Opens a passkey's wrapped data key with a PRF output into a session; false when it does not
     * open.
     */
    private boolean openWithPasskey(Passkey p, byte[] prf, String sessionId) {
        if (prf == null || prf.length != KeyWrap.PRF_BYTES) {
            return false;
        }

        byte[] unlockKey = KeyWrap.passkeyUnlockKey(prf);
        byte[] dataKey = null;

        try {
            dataKey =
                    KeyWrap.unwrap(
                            unlockKey,
                            open(p.wrappedKey().orElseThrow(), passkeyContext(p.id())),
                            passkeyAad(p.userId(), p.id()));
            unlocked.put(sessionId, p.userId(), dataKey);
            return true;
        } catch (CryptoException e) {
            return false;
        } finally {
            KeyWrap.wipe(unlockKey);
            KeyWrap.wipe(dataKey);
        }
    }

    /**
     * Refuses to delete a method that unlocks when it is the user's last one and a private key is
     * stored: that key would never open again. Audited as denied (outside any transaction, so the
     * row stays).
     */
    private void refuseLastUnlockMethod(long userId, String action, String target) {
        UnlockState s = state(userId, null);
        int left = s.passkeys() + (s.passphrase() ? 1 : 0);

        if (left <= 1 && certificates.hasPrivateKey(userId)) {
            audit.record(
                    AuditEvent.builder(action, AuditOutcome.DENIED)
                            .userId(userId)
                            .target(target)
                            .detail("reason", RefusedException.Reason.LAST_UNLOCK_METHOD.id())
                            .build());
            throw new RefusedException(
                    RefusedException.Reason.LAST_UNLOCK_METHOD,
                    "this is your last way to unlock "
                            + "and a private key is stored: add another passkey or a passphrase, or delete your certificates first");
        }
    }

    /** The session's data key, or a new one for a user with no method that unlocks yet. */
    private byte[] dataKeyForNewMethod(long userId, String sessionId) {
        if (!methods.hasUnlockMethod(userId)) {
            return KeyWrap.newDataKey(random);
        }

        return unlocked.dataKey(sessionId, userId).orElseThrow(() -> locked(userId));
    }

    private void requireUnlockedIfHasMethod(long userId, String sessionId) {
        if (methods.hasUnlockMethod(userId) && !unlocked.isUnlocked(sessionId, userId)) {
            throw locked(userId);
        }
    }

    private LockedException locked(long userId) {
        UnlockState s = state(userId, null);
        List<String> with = new ArrayList<>();

        if (s.passkeys() > 0) {
            with.add(PASSKEY);
        }

        if (s.passphrase()) {
            with.add(PASSPHRASE);
        }

        return new LockedException(with);
    }

    private String wrapForPasskey(long userId, long passkeyId, byte[] prf, byte[] dataKey) {
        if (prf.length != KeyWrap.PRF_BYTES) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "prf: the PRF output has 32 bytes");
        }

        byte[] unlockKey = KeyWrap.passkeyUnlockKey(prf);

        try {
            return seal(
                    KeyWrap.wrap(unlockKey, dataKey, passkeyAad(userId, passkeyId), random),
                    passkeyContext(passkeyId));
        } finally {
            KeyWrap.wipe(unlockKey);
        }
    }

    private boolean isSignInPassword(long userId, char[] passphrase) {
        Optional<String> userName = users.localUserName(userId);

        if (userName.isEmpty()) {
            return false;
        }

        Optional<LocalCredential> credential = users.findCredential(userName.get());
        return credential.isPresent()
                && encoder.matches(new String(passphrase), credential.get().passwordHash());
    }

    private void limit(long userId, String client) {
        if (!unlockByUser.allowed(Long.toString(userId)) || !unlockByClient.allowed(client)) {
            audit.record(
                    AuditEvent.builder(UNLOCK, AuditOutcome.DENIED)
                            .userId(userId)
                            .target(Long.toString(userId))
                            .client(client)
                            .detail("reason", "limited")
                            .build());
            throw new RefusedException(
                    RefusedException.Reason.LIMITED, "too many failed unlocks; wait a minute");
        }
    }

    private void failed(long userId, String client) {
        unlockByUser.failed(Long.toString(userId));
        unlockByClient.failed(client);
    }

    private void unlockFailed(
            long userId, String client, String method, Long passkeyId, String reason) {
        audit.record(
                AuditEvent.builder(UNLOCK, AuditOutcome.FAILED)
                        .userId(userId)
                        .target(Long.toString(userId))
                        .client(client)
                        .detail("method", method)
                        .detail(PASSKEY, passkeyId == null ? null : Long.toString(passkeyId))
                        .detail("reason", reason)
                        .build());
    }

    private static RefusedException unlockFailed() {
        return new RefusedException(
                RefusedException.Reason.UNLOCK_FAILED, "that does not unlock your keys");
    }

    private String seal(byte[] wrapped, String context) {
        return Base64.getEncoder().encodeToString(keyring.seal(wrapped, context));
    }

    private byte[] open(String sealed, String context) {
        return keyring.open(Base64.getDecoder().decode(sealed), context);
    }

    private static String passkeyAad(long userId, long passkeyId) {
        return "data-key|user:" + userId + "|passkey:" + passkeyId;
    }

    private static String passphraseAad(long userId) {
        return "data-key|user:" + userId + "|passphrase";
    }

    private static String passkeyContext(long passkeyId) {
        return "passkey.wrapped_key:" + passkeyId;
    }

    private static String passphraseContext(long userId) {
        return "unlock_passphrase.wrapped_key:" + userId;
    }

    private static void wipe(char[] secret) {
        if (secret != null) {
            Arrays.fill(secret, '\0');
        }
    }

    @Override
    public int deletePendingPasskeys(Instant before) {
        return methods.deletePendingBefore(before);
    }
}
