package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.BootstrapSettings;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.crypto.EnvironmentMasterKeySource;
import com.ratchetrelay.ui.crypto.FileMasterKeySource;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.crypto.MasterKey;
import com.ratchetrelay.ui.crypto.MasterKeySource;
import com.ratchetrelay.ui.exception.CryptoException;
import com.ratchetrelay.ui.exception.SetupException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.model.setup.DatabaseConfig;
import com.ratchetrelay.ui.model.setup.DatabaseKind;
import com.ratchetrelay.ui.model.setup.DatabaseProbe;
import com.ratchetrelay.ui.model.setup.Install;
import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.model.setup.MasterKeyChoice;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.setup.SetupStatus;
import com.ratchetrelay.ui.model.setup.SetupStep;
import com.ratchetrelay.ui.model.setup.StepState;
import com.ratchetrelay.ui.model.setup.TokenCheck;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.MailSettingService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.support.DataDirectory;
import com.ratchetrelay.ui.support.FailureLimiter;
import com.ratchetrelay.ui.support.SetupToken;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;

/**
 * The {@link SetupService}. At start (before the web server opens) it applies the presets, opens
 * the database the bootstrap names, checks the master key against the stored check value (a wrong
 * or missing key stops the start), and prints a new setup token while setup is not finished.
 */
public final class SetupServiceImpl implements SetupService, SmartInitializingSingleton {

    /** The SQLite file name in the data directory. */
    public static final String SQLITE_FILE = "ratchet-ui.db";

    private static final Logger LOG = LoggerFactory.getLogger(SetupServiceImpl.class);
    private static final byte[] KEY_CHECK =
            "ratchet-ui key check v1".getBytes(StandardCharsets.UTF_8);
    private static final String KEY_CHECK_CONTEXT = "install.key_check";

    private final BootstrapSettings settings;
    private final DataDirectory dataDirectory;
    private final Database database;
    private final InstallRepository installs;
    private final Keyring keyring;
    private final EnvironmentMasterKeySource environmentKey;
    private final FileMasterKeySource fileKey;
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
    private final ReentrantLock lock = new ReentrantLock();

    private volatile SetupToken token;
    private volatile PublicUrl pendingPublicUrl;

    /**
     * @param settings the bootstrap values
     * @param dataDirectory the data directory
     * @param database the database (not open yet)
     * @param installs the install row
     * @param keyring the keyring
     * @param environmentKey the master key from the environment
     * @param fileKey the master key file
     * @param clock the clock
     * @param random the source of randomness
     * @param loginMethods the login methods (step 5)
     * @param registration the registration settings (step 6)
     * @param recovery the recovery setting (step 7)
     * @param audit the audit log
     * @param users the users (step 9)
     * @param mail the mail settings (step 8)
     */
    public SetupServiceImpl(
            BootstrapSettings settings,
            DataDirectory dataDirectory,
            Database database,
            InstallRepository installs,
            Keyring keyring,
            EnvironmentMasterKeySource environmentKey,
            FileMasterKeySource fileKey,
            Clock clock,
            SecureRandom random,
            LoginMethodService loginMethods,
            RegistrationSettingService registration,
            RecoverySettingService recovery,
            AuditService audit,
            UserRepository users,
            MailSettingService mail,
            UnlockMethodRepository unlockMethods) {
        this.settings = settings;
        this.dataDirectory = dataDirectory;
        this.database = database;
        this.installs = installs;
        this.keyring = keyring;
        this.environmentKey = environmentKey;
        this.fileKey = fileKey;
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
    }

    /** Runs at start, before the web server opens: a failure stops the start. */
    @Override
    public void afterSingletonsInstantiated() {
        lock.lock();

        try {
            advance();

            if (!isDone()) {
                String text = SetupToken.newText(random);
                token = SetupToken.of(text);
                LOG.info(
                        "Setup is not finished. Setup token: {} (valid until setup finishes or the next restart)",
                        text);
            }
        } finally {
            lock.unlock();
        }
    }

    @Override
    public SetupStatus status() {
        Optional<Install> install = install();
        Map<SetupStep, StepState> steps = new EnumMap<>(SetupStep.class);

        for (SetupStep step : SetupStep.values()) {
            steps.put(step, StepState.TODO);
        }

        steps.put(
                SetupStep.PUBLIC_URL,
                settings.isPreset(BootstrapSettings.PUBLIC_URL)
                        ? StepState.PRESET
                        : publicUrl().isPresent() ? StepState.DONE : StepState.TODO);
        steps.put(
                SetupStep.DATABASE,
                settings.isPreset(BootstrapSettings.DB_KIND)
                        ? StepState.PRESET
                        : install.isPresent() ? StepState.DONE : StepState.TODO);
        steps.put(
                SetupStep.MASTER_KEY,
                masterKeyPreset()
                        ? StepState.PRESET
                        : install.isPresent() && done(install.get(), SetupStep.MASTER_KEY)
                                ? StepState.DONE
                                : StepState.TODO);
        steps.put(SetupStep.LOGIN_METHODS, loginMethodsState());
        Registration r = registration.current();
        steps.put(
                SetupStep.REGISTRATION,
                r.modePreset()
                        ? StepState.PRESET
                        : r.mode().isPresent() ? StepState.DONE : StepState.TODO);
        steps.put(
                SetupStep.RECOVERY,
                recovery.isPreset()
                        ? StepState.PRESET
                        : recovery.clearAdminsByDefault().isPresent()
                                ? StepState.DONE
                                : StepState.TODO);
        steps.put(
                SetupStep.SMTP,
                mail.isPreset()
                        ? StepState.PRESET
                        : mail.enabled().isPresent() ? StepState.DONE : StepState.TODO);
        // Step 9 is done once the first user has a passkey or passphrase that unlocks (U3a).
        steps.put(
                SetupStep.FIRST_ACCOUNT,
                install.isPresent() && users.any() && unlockMethods.anyUnlockMethod()
                        ? StepState.DONE
                        : StepState.TODO);
        boolean done = isDone();

        if (done) {
            steps.put(SetupStep.FIRST_CLUSTER, StepState.DONE);
        }

        return new SetupStatus(done, steps);
    }

    @Override
    public boolean isDone() {
        Optional<Install> install = install();
        return install.isPresent() && install.get().state() == InstallState.DONE;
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
        Optional<String> known = settings.get(BootstrapSettings.PUBLIC_URL);

        if (known.isPresent()) {
            return Optional.of(PublicUrl.parse(known.get()));
        }

        return Optional.ofNullable(pendingPublicUrl);
    }

    @Override
    public PublicUrl setPublicUrl(String url) {
        lock.lock();

        try {
            requireNotFinished();

            if (settings.isPreset(BootstrapSettings.PUBLIC_URL)) {
                throw new SetupException(
                        SetupException.Reason.PRESET,
                        "the public URL is set by ratchet.ui.public-url (RATCHET_UI_PUBLIC_URL)");
            }

            if (install().isPresent()) {
                throw new SetupException(
                        SetupException.Reason.ALREADY_DONE,
                        "the public URL is fixed once the database step is done");
            }

            PublicUrl parsed = PublicUrl.parse(url);
            pendingPublicUrl = parsed;
            audit.record(
                    AuditEvent.builder("setup.public-url", AuditOutcome.OK)
                            .detail("url", parsed.value())
                            .build());
            advance();
            return parsed;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public DatabaseProbe testDatabase(DatabaseConfig config) {
        return database.probe(config);
    }

    @Override
    public DatabaseConfig sqliteInDataDirectory() {
        return DatabaseConfig.sqlite(dataDirectory.resolve(SQLITE_FILE));
    }

    @Override
    public void setDatabase(DatabaseConfig config) {
        lock.lock();

        try {
            requireNotFinished();

            if (settings.isPreset(BootstrapSettings.DB_KIND)) {
                throw new SetupException(
                        SetupException.Reason.PRESET,
                        "the database is set by ratchet.ui.db.* (RATCHET_UI_DB_*)");
            }

            if (install().isPresent()) {
                throw new SetupException(
                        SetupException.Reason.ALREADY_DONE, "the database step is done");
            }

            if (publicUrl().isEmpty()) {
                throw new SetupException(
                        SetupException.Reason.OUT_OF_ORDER, "set the public URL first (step 2)");
            }

            DatabaseProbe probe = database.probe(config);

            if (!probe.isOk()) {
                throw new SetupException(
                        SetupException.Reason.INVALID,
                        "the database cannot be used: " + probe.problem().orElse("unknown"));
            }

            openDatabase(config);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void setMasterKey(MasterKeyChoice choice) {
        lock.lock();

        try {
            requireNotFinished();

            if (masterKeyPreset()) {
                throw new SetupException(
                        SetupException.Reason.PRESET,
                        "the master key is set by RATCHET_UI_MASTER_KEY or ratchet.ui.master-key.source");
            }

            Optional<Install> install = install();

            if (install.isEmpty()) {
                throw new SetupException(
                        SetupException.Reason.OUT_OF_ORDER, "choose the database first (step 3)");
            }

            if (done(install.get(), SetupStep.MASTER_KEY)) {
                throw new SetupException(
                        SetupException.Reason.ALREADY_DONE, "the master key step is done");
            }

            MasterKey key;

            try {
                key =
                        choice == MasterKeyChoice.FILE
                                ? fileKey.loadOrCreate()
                                : environmentKey.load();
            } catch (CryptoException e) {
                throw new SetupException(SetupException.Reason.INVALID, e.getMessage());
            }

            completeMasterKey(choice.id(), key);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void requireStepOpen(SetupStep step) {
        if (step.atOrBefore(SetupStep.MASTER_KEY)) {
            throw new IllegalArgumentException("only steps 5 to 10 are checked here");
        }

        requireNotFinished();
        SetupStatus status = status();

        if (step.atOrBefore(SetupStep.SMTP) && users.any()) {
            throw new SetupException(
                    SetupException.Reason.ALREADY_DONE,
                    "the first account exists: admins change this in the admin pages");
        }

        for (SetupStep before :
                List.of(
                        SetupStep.MASTER_KEY,
                        SetupStep.LOGIN_METHODS,
                        SetupStep.REGISTRATION,
                        SetupStep.RECOVERY,
                        SetupStep.SMTP,
                        SetupStep.FIRST_ACCOUNT)) {
            if (before.ordinal() < step.ordinal() && status.state(before) == StepState.TODO) {
                throw new SetupException(
                        SetupException.Reason.OUT_OF_ORDER,
                        "do step "
                                + before.number()
                                + " first ("
                                + before.name().toLowerCase(Locale.ROOT).replace('_', ' ')
                                + ")");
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

    /**
     * Applies whatever is known: presets, the stored database, the stored master key. Runs under
     * the lock.
     */
    private void advance() {
        if (!database.isOpen() && publicUrl().isPresent()) {
            Optional<DatabaseConfig> configured = configuredDatabase();

            if (configured.isPresent()) {
                openDatabase(configured.get());
            }
        }

        Optional<Install> install = install();

        if (install.isEmpty()) {
            return;
        }

        if (done(install.get(), SetupStep.MASTER_KEY)) {
            if (!keyring.isReady()) {
                checkMasterKey(install.get());
            }

            return;
        }

        Optional<String> source = settings.get(BootstrapSettings.MASTER_KEY_SOURCE);

        if (environmentKey.isAvailable() && source.isEmpty()) {
            completeMasterKey(EnvironmentMasterKeySource.KIND, environmentKey.load());
        } else if (source.isPresent() && settings.isPreset(BootstrapSettings.MASTER_KEY_SOURCE)) {
            MasterKey key =
                    FileMasterKeySource.KIND.equals(source.get())
                            ? fileKey.loadOrCreate()
                            : sourceFor(source.get()).load();
            completeMasterKey(source.get(), key);
        }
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

    private void openDatabase(DatabaseConfig config) {
        database.open(config);
        installs.createIfMissing(SetupStep.DATABASE.name(), clock.instant());
        Map<String, String> values = new TreeMap<>();
        values.put(BootstrapSettings.PUBLIC_URL, publicUrl().orElseThrow().value());
        values.put(BootstrapSettings.DB_KIND, config.kind().id());
        values.put(BootstrapSettings.DB_URL, config.url());
        config.username().ifPresent(u -> values.put(BootstrapSettings.DB_USERNAME, u));
        config.password().ifPresent(p -> values.put(BootstrapSettings.DB_PASSWORD, p));
        settings.store(values);
        LOG.info("Database open: {}", config);
        audit.record(
                AuditEvent.builder("setup.database", AuditOutcome.OK)
                        .detail("kind", config.kind().id())
                        .detail(
                                "preset",
                                settings.isPreset(BootstrapSettings.DB_KIND) ? "true" : null)
                        .build());
    }

    private Optional<DatabaseConfig> configuredDatabase() {
        Optional<String> kind = settings.get(BootstrapSettings.DB_KIND);

        if (kind.isEmpty()) {
            return Optional.empty();
        }

        DatabaseKind k;

        try {
            k = DatabaseKind.fromId(kind.get());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(BootstrapSettings.DB_KIND + ": " + e.getMessage(), e);
        }

        if (k == DatabaseKind.SQLITE) {
            Optional<String> url = settings.get(BootstrapSettings.DB_URL);
            return Optional.of(
                    url.isPresent() && url.get().startsWith("jdbc:sqlite:")
                            ? DatabaseConfig.sqlite(
                                    Path.of(url.get().substring("jdbc:sqlite:".length())))
                            : sqliteInDataDirectory());
        }

        String url =
                settings.get(BootstrapSettings.DB_URL)
                        .orElseThrow(() ->
                                new IllegalStateException(
                                        BootstrapSettings.DB_URL + " is needed for PostgreSQL"));

        try {
            return Optional.of(
                    DatabaseConfig.postgresql(
                            url,
                            settings.get(BootstrapSettings.DB_USERNAME).orElse(null),
                            settings.get(BootstrapSettings.DB_PASSWORD).orElse("")));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("the PostgreSQL settings: " + e.getMessage(), e);
        }
    }

    private void completeMasterKey(String source, MasterKey key) {
        keyring.use(key);
        String check =
                Base64.getEncoder().encodeToString(keyring.seal(KEY_CHECK, KEY_CHECK_CONTEXT));
        installs.masterKey(SetupStep.MASTER_KEY.name(), key.id(), check);
        settings.store(Map.of(BootstrapSettings.MASTER_KEY_SOURCE, source));
        LOG.info("Master key in use: {} (source {})", key.id(), source);
        audit.record(
                AuditEvent.builder("setup.master-key", AuditOutcome.OK)
                        .detail("source", source)
                        .detail("key-id", key.id())
                        .detail("preset", masterKeyPreset() ? "true" : null)
                        .build());

        if (FileMasterKeySource.KIND.equals(source)) {
            LOG.warn(
                    "The master key is in a file in the data directory: for development only. Anyone who can read "
                            + "the data directory can read every secret. Use RATCHET_UI_MASTER_KEY in production.");
        }
    }

    /** At start: the key in use must open the stored check value, or the start stops. */
    private void checkMasterKey(Install install) {
        String source =
                settings.get(BootstrapSettings.MASTER_KEY_SOURCE)
                        .orElse(
                                environmentKey.isAvailable()
                                        ? EnvironmentMasterKeySource.KIND
                                        : FileMasterKeySource.KIND);
        MasterKey key;

        try {
            key = sourceFor(source).load();
        } catch (CryptoException e) {
            throw new IllegalStateException("Cannot start: " + e.getMessage(), e);
        }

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
                            + source
                            + ") is not the one this install was set up with ("
                            + expected
                            + "). "
                            + e.getMessage(),
                    e);
        }

        LOG.info("Master key checked: {} (source {})", key.id(), source);
    }

    private MasterKeySource sourceFor(String source) {
        if (EnvironmentMasterKeySource.KIND.equals(source)) {
            return environmentKey;
        }

        if (FileMasterKeySource.KIND.equals(source)) {
            return fileKey;
        }

        throw new IllegalStateException(
                BootstrapSettings.MASTER_KEY_SOURCE
                        + ": unknown source \""
                        + source
                        + "\": environment or file");
    }

    private boolean masterKeyPreset() {
        return environmentKey.isAvailable()
                || settings.isPreset(BootstrapSettings.MASTER_KEY_SOURCE);
    }

    private Optional<Install> install() {
        return database.isOpen() ? installs.find() : Optional.empty();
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
