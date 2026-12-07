package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.crypto.MasterKey;
import com.ratchetrelay.ui.crypto.MasterKeySource;
import com.ratchetrelay.ui.exception.CryptoException;
import com.ratchetrelay.ui.exception.SetupException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.setup.DatabaseServer;
import com.ratchetrelay.ui.model.setup.Install;
import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.model.setup.MasterKeyInfo;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.setup.SetupStatus;
import com.ratchetrelay.ui.model.setup.SetupStep;
import com.ratchetrelay.ui.model.setup.StepState;
import com.ratchetrelay.ui.model.setup.TokenCheck;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.MailSettingService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.support.FailureLimiter;
import com.ratchetrelay.ui.support.SetupToken;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;

/**
 * The {@link SetupService}. At start (before the web server opens) it makes the install row, loads
 * the master key (a missing or unusable key stops the start), checks it against the stored check
 * value once the master key step bound it (a different key stops the start), and prints a new setup
 * token while setup is not finished. The database is open by then: it is required at start.
 */
public final class SetupServiceImpl implements SetupService, SmartInitializingSingleton {

    private static final Logger LOG = LoggerFactory.getLogger(SetupServiceImpl.class);
    private static final byte[] KEY_CHECK =
            "ratchet-ui key check v1".getBytes(StandardCharsets.UTF_8);
    private static final String KEY_CHECK_CONTEXT = "install.key_check";

    private final RatchetUiConfiguration ui;
    private final Database database;
    private final InstallRepository installs;
    private final Keyring keyring;
    private final MasterKeySource masterKeySource;
    private final Clock clock;
    private final SecureRandom random;
    private final FailureLimiter limiter;
    private final LoginMethodService loginMethods;
    private final RegistrationSettingService registration;
    private final RecoverySettingService recovery;
    private final AuditService audit;
    private final UserRepository users;
    private final UnlockMethodRepository unlockMethods;
    private final MailSettingService mail;
    private final ClusterRepository clusters;
    private final ReentrantLock lock = new ReentrantLock();

    private volatile SetupToken token;
    private volatile MasterKey loadedKey;

    /**
     * @param ui the properties (the public URL preset)
     * @param database the database (open)
     * @param installs the install row
     * @param keyring the keyring
     * @param masterKeySource where the master key comes from
     * @param clock the clock
     * @param random the source of randomness
     * @param loginMethods the login methods (the authentication step)
     * @param registration the registration settings
     * @param recovery the recovery setting
     * @param audit the audit log
     * @param users the users (the first account)
     * @param mail the mail settings
     * @param unlockMethods the unlock methods (the unlock step)
     * @param clusters the clusters (the cluster step's pending one)
     */
    public SetupServiceImpl(
            RatchetUiConfiguration ui,
            Database database,
            InstallRepository installs,
            Keyring keyring,
            MasterKeySource masterKeySource,
            Clock clock,
            SecureRandom random,
            LoginMethodService loginMethods,
            RegistrationSettingService registration,
            RecoverySettingService recovery,
            AuditService audit,
            UserRepository users,
            MailSettingService mail,
            UnlockMethodRepository unlockMethods,
            ClusterRepository clusters) {
        this.ui = ui;
        this.database = database;
        this.installs = installs;
        this.keyring = keyring;
        this.masterKeySource = masterKeySource;
        this.clock = clock;
        this.random = random;
        this.limiter = new FailureLimiter(clock, 5, Duration.ofMinutes(1));
        this.loginMethods = loginMethods;
        this.registration = registration;
        this.recovery = recovery;
        this.audit = audit;
        this.users = users;
        this.mail = mail;
        this.unlockMethods = unlockMethods;
        this.clusters = clusters;
    }

    /** Runs at start, before the web server opens: a failure stops the start. */
    @Override
    public void afterSingletonsInstantiated() {
        lock.lock();

        try {
            LOG.info("Database: {}", database.server());
            Install install = installs.createIfMissing(SetupStep.DATABASE.name(), clock.instant());

            try {
                loadedKey = masterKeySource.load();
            } catch (CryptoException e) {
                throw new IllegalStateException("Cannot start: " + e.getMessage(), e);
            }

            boolean bound = done(install, SetupStep.MASTER_KEY);

            if (bound) {
                checkMasterKey(install, loadedKey);
            }

            if (!isDone()) {
                String text = SetupToken.newText(random);
                token = SetupToken.of(text);
                LOG.info(
                        "Setup is not finished. Setup token: {} (valid until setup finishes or the next restart)",
                        text);
            }

            if (!bound) {
                LOG.warn(
                        "The master key {} (from {}) is bound to this install at setup step 4. {}",
                        loadedKey.id(),
                        masterKeySource.describe(),
                        MASTER_KEY_WARNING);
            }
        } finally {
            lock.unlock();
        }
    }

    @Override
    public SetupStatus status(boolean setupSession) {
        Install install = install();
        boolean done = install.state() == InstallState.DONE;
        Map<SetupStep, StepState> steps = new EnumMap<>(SetupStep.class);

        for (SetupStep step : SetupStep.values()) {
            steps.put(step, done ? StepState.DONE : StepState.TODO);
        }

        if (done) {
            return new SetupStatus(true, SetupStatus.order(false), steps);
        }

        boolean verification = registration.localEmailVerificationRequired();
        // Done for every browser once the token opened a session anywhere: another browser then
        // meets 403 at the steps until it opens its own.
        steps.put(
                SetupStep.TOKEN,
                setupSession || install.setupStartedAt().isPresent()
                        ? StepState.DONE
                        : StepState.TODO);
        steps.put(
                SetupStep.PUBLIC_URL,
                publicUrlPreset().isPresent()
                        ? StepState.PRESET
                        : install.publicUrl().isPresent() ? StepState.DONE : StepState.TODO);
        steps.put(SetupStep.DATABASE, StepState.DONE);
        steps.put(
                SetupStep.MASTER_KEY,
                done(install, SetupStep.MASTER_KEY) ? StepState.DONE : StepState.TODO);
        steps.put(SetupStep.AUTHENTICATION, loginMethodsState());
        steps.put(
                SetupStep.SMTP,
                mail.isPreset()
                        ? StepState.PRESET
                        : mail.enabled().isPresent() ? StepState.DONE : StepState.TODO);
        Optional<Long> first = install.firstUserId();
        steps.put(
                SetupStep.FIRST_ACCOUNT,
                first.isPresent() && !mustConfirm(first.get(), verification)
                        ? StepState.DONE
                        : StepState.TODO);
        // Registration and recovery are done once a value is in force, stored or from a property;
        // the wizard may still change them (R3).
        Registration r = registration.current();
        steps.put(SetupStep.REGISTRATION, r.mode().isPresent() ? StepState.DONE : StepState.TODO);
        steps.put(
                SetupStep.RECOVERY,
                recovery.clearAdminsByDefault().value().isPresent()
                        ? StepState.DONE
                        : StepState.TODO);
        steps.put(
                SetupStep.UNLOCK,
                first.isPresent() && unlockMethods.hasUnlockMethod(first.get())
                        ? StepState.DONE
                        : StepState.TODO);
        return new SetupStatus(false, SetupStatus.order(verification), steps);
    }

    @Override
    public Optional<Long> firstUserId() {
        return install().firstUserId();
    }

    @Override
    public boolean isDone() {
        return install().state() == InstallState.DONE;
    }

    @Override
    public TokenCheck checkToken(String input, String client) {
        SetupToken current = token;

        if (isDone() || current == null) {
            return TokenCheck.SETUP_DONE;
        }

        if (!limiter.allowed(client)) {
            audit.record(
                    AuditEvent.builder("setup.session", AuditOutcome.DENIED)
                            .client(client)
                            .error("too many wrong setup tokens")
                            .build());
            return TokenCheck.LIMITED;
        }

        if (current.matches(input)) {
            installs.setupStarted(clock.instant());
            audit.record(
                    AuditEvent.builder("setup.session", AuditOutcome.OK).client(client).build());
            return TokenCheck.ACCEPTED;
        }

        limiter.failed(client);
        LOG.warn("A wrong setup token came from {}", client);
        audit.record(
                AuditEvent.builder("setup.session", AuditOutcome.FAILED)
                        .client(client)
                        .error("wrong setup token")
                        .build());
        return TokenCheck.REFUSED;
    }

    @Override
    public Optional<PublicUrl> publicUrl() {
        Optional<String> known = publicUrlPreset().or(() -> install().publicUrl());
        return known.map(PublicUrl::parse);
    }

    @Override
    public PublicUrl setPublicUrl(String url) {
        lock.lock();

        try {
            requireNotFinished();

            if (publicUrlPreset().isPresent()) {
                throw new SetupException(
                        SetupException.Reason.PRESET,
                        "the public URL is set by ratchet.ui.public-url (RATCHET_UI_PUBLIC_URL)");
            }

            if (done(install(), SetupStep.MASTER_KEY)) {
                throw new SetupException(
                        SetupException.Reason.ALREADY_DONE,
                        "the public URL is fixed once the master key step is done");
            }

            PublicUrl parsed = PublicUrl.parse(url);
            installs.publicUrl(parsed.value());
            audit.record(
                    AuditEvent.builder("setup.public-url", AuditOutcome.OK)
                            .detail("url", parsed.value())
                            .build());
            return parsed;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public DatabaseServer database() {
        return database.server();
    }

    @Override
    public MasterKeyInfo masterKey() {
        return new MasterKeyInfo(
                loadedKey.id(), masterKeySource.describe(), done(install(), SetupStep.MASTER_KEY));
    }

    @Override
    public void confirmMasterKey(boolean keyStored) {
        lock.lock();

        try {
            requireNotFinished();

            if (done(install(), SetupStep.MASTER_KEY)) {
                throw new SetupException(
                        SetupException.Reason.ALREADY_DONE, "the master key step is done");
            }

            if (publicUrl().isEmpty()) {
                throw new SetupException(
                        SetupException.Reason.OUT_OF_ORDER, "set the public URL first (step 2)");
            }

            if (!keyStored) {
                throw new SetupException(
                        SetupException.Reason.INVALID,
                        "confirm that a copy of the master key is kept outside this server"
                                + " (keyStored: true)");
            }

            completeMasterKey(loadedKey);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void requireStepOpen(SetupStep step) {
        if (step.atOrBefore(SetupStep.MASTER_KEY) || step == SetupStep.UNLOCK) {
            throw new IllegalArgumentException("not a step checked here: " + step.id());
        }

        requireNotFinished();
        SetupStatus status = status(true);

        for (SetupStep before : status.before(step)) {
            if (status.state(before) == StepState.TODO) {
                throw new SetupException(
                        SetupException.Reason.OUT_OF_ORDER,
                        "do the step " + before.id() + " first");
            }
        }
    }

    @Override
    public void finishSetup(long userId, long clusterId) {
        if (!installs.finish()) {
            throw new SetupException(SetupException.Reason.ALREADY_DONE, "setup is finished");
        }

        audit.record(
                AuditEvent.builder("setup.finish", AuditOutcome.OK)
                        .userId(userId)
                        .target(Long.toString(clusterId))
                        .clusterId(clusterId)
                        .build());
        LOG.info("Setup is finished: the setup token is void");
    }

    @Override
    public Optional<Cluster> pendingFirstCluster() {
        if (isDone()) {
            return Optional.empty();
        }

        // Before setup finishes no one but the first account adds a cluster.
        Optional<Long> first = firstUserId();

        if (first.isEmpty()) {
            return Optional.empty();
        }

        return clusters.pendingCreatedBy(first.get()).stream()
                .filter(c -> c.mode() == ClusterMode.ISSUED)
                .findFirst();
    }

    /**
     * Whether the first account still has to confirm its address: verification is required, it has
     * a local account, and no confirmed address.
     */
    private boolean mustConfirm(long userId, boolean verification) {
        if (!verification || users.localUserName(userId).isEmpty()) {
            return false;
        }

        Optional<AppUser> user = users.find(userId);
        return user.isPresent() && (user.get().email().isEmpty() || !user.get().emailVerified());
    }

    private StepState loginMethodsState() {
        boolean preset = false;
        boolean stored = false;

        for (LoginMethod m : loginMethods.list()) {
            // Passkey sign-in never counts: an account must exist before a passkey is enrolled.
            if (m.enabled() && m.kind() != LoginMethodKind.PASSKEY) {
                preset |= m.preset();
                stored |= !m.preset();
            }
        }

        return preset ? StepState.PRESET : stored ? StepState.DONE : StepState.TODO;
    }

    private void completeMasterKey(MasterKey key) {
        keyring.use(key);
        String check =
                Base64.getEncoder().encodeToString(keyring.seal(KEY_CHECK, KEY_CHECK_CONTEXT));
        installs.masterKey(SetupStep.MASTER_KEY.name(), key.id(), check);
        String source = masterKeySource.describe();
        LOG.info("Master key bound to this install: {} (from {})", key.id(), source);
        audit.record(
                AuditEvent.builder("setup.master-key", AuditOutcome.OK)
                        .detail("key-id", key.id())
                        .detail("source", source)
                        .build());
    }

    /** At start: the key loaded must open the stored check value, or the start stops. */
    private void checkMasterKey(Install install, MasterKey key) {
        String expected = install.masterKeyId().orElse("?");
        byte[] sealed = Base64.getDecoder().decode(install.keyCheck().orElse(""));
        keyring.use(key);

        try {
            byte[] opened = keyring.open(sealed, KEY_CHECK_CONTEXT);

            if (!MessageDigest.isEqual(opened, KEY_CHECK)) {
                throw new CryptoException("the key check value is wrong");
            }
        } catch (CryptoException e) {
            keyring.use(null);
            throw new IllegalStateException(
                    "Cannot start: the master key ("
                            + key.id()
                            + ", from "
                            + masterKeySource.describe()
                            + ") is not the one this install was set up with ("
                            + expected
                            + "). "
                            + e.getMessage(),
                    e);
        }

        LOG.info("Master key checked: {} (from {})", key.id(), masterKeySource.describe());
    }

    private Optional<String> publicUrlPreset() {
        String value = ui.publicUrl();
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(value.strip());
    }

    private Install install() {
        return installs.find()
                .orElseThrow(() -> new IllegalStateException("the install row is missing"));
    }

    private void requireNotFinished() {
        if (isDone()) {
            throw new SetupException(SetupException.Reason.ALREADY_DONE, "setup is finished");
        }
    }

    private static boolean done(Install install, SetupStep step) {
        return install.state() == InstallState.DONE
                || step.atOrBefore(SetupStep.valueOf(install.stepDone()));
    }
}
