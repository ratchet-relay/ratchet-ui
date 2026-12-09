package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.ConfigFile;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.DatabaseConfiguration;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.config.Tls;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.crypto.MasterKey;
import com.ratchetrelay.ui.crypto.MasterKeySource;
import com.ratchetrelay.ui.event.DatabaseOpenedEvent;
import com.ratchetrelay.ui.exception.ConfigFileException;
import com.ratchetrelay.ui.exception.CryptoException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SetupException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.setup.Blocked;
import com.ratchetrelay.ui.model.setup.DatabaseConfig;
import com.ratchetrelay.ui.model.setup.Environment;
import com.ratchetrelay.ui.model.setup.Install;
import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.model.setup.MasterKeyStep;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.setup.SetupStatus;
import com.ratchetrelay.ui.model.setup.SetupStep;
import com.ratchetrelay.ui.model.setup.StepState;
import com.ratchetrelay.ui.model.setup.TlsCertificate;
import com.ratchetrelay.ui.model.setup.TlsWarning;
import com.ratchetrelay.ui.model.setup.TokenCheck;
import com.ratchetrelay.ui.model.setup.VariableSetting;
import com.ratchetrelay.ui.model.user.AppUser;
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
import com.ratchetrelay.ui.support.FailureLimiter;
import com.ratchetrelay.ui.support.LogToken;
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
import org.springframework.context.ApplicationListener;
import org.springframework.core.Ordered;

/**
 * The {@link SetupService}. At start (before the web server opens) it loads the master key the
 * config file names (a bad one is remembered, not fatal), then opens the database (retried in the
 * background while it cannot be opened: the UI is then blocked, and prints no token). When the
 * database opens it makes the install row, checks the key bound at the master key step (a different
 * or unusable key blocks the UI), and prints the setup token while setup is not finished: the one
 * stored in the install row, which the first instance to start sets for all.
 */
public final class SetupServiceImpl
    implements SetupService,
        SmartInitializingSingleton,
        ApplicationListener<DatabaseOpenedEvent>,
        Ordered {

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
  private final ConfigFile configFile;
  private final Tls tls;
  private final ReentrantLock lock = new ReentrantLock();

  private volatile LogToken token;
  private volatile Blocked startBlocked;
  private volatile Blocked keyBlocked;
  private volatile LoadedKey loadedKey;
  private volatile String keyProblem;

  /**
   * @param ui the properties (the presets)
   * @param database the database (closed until opened)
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
   * @param configFile the operator's config file
   * @param tls how the app serves its port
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
      ConfigFile configFile,
      Tls tls) {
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
    this.configFile = configFile;
    this.tls = tls;
  }

  /** First among the listeners of the opened database: the others read the install row. */
  @Override
  public int getOrder() {
    return Ordered.HIGHEST_PRECEDENCE;
  }

  /** Runs at start, before the web server opens. Never stops the start. */
  @Override
  public void afterSingletonsInstantiated() {
    lock.lock();

    try {
      loadGivenKey();
      Optional<DatabaseConfig> config;

      try {
        RatchetUiConfiguration.Db db = ui.db();
        config = DatabaseConfiguration.config(db.url(), db.username(), db.password());
      } catch (IllegalArgumentException e) {
        startBlocked = Blocked.DATABASE_ERROR;
        LOG.error(
            "The database settings in force cannot be used: {}. Fix them and restart.",
            e.getMessage());
        return;
      }

      // The config file is checked at start: this is only a property set to nothing above it.
      if (config.isEmpty()) {
        throw new ConfigFileException(
            "the database URL and user are set to nothing above the config file");
      }

      database.openOrRetry(config.get(), ui.db().retry());
    } finally {
      lock.unlock();
    }
  }

  /** The database opened, at start or once reachable. */
  @Override
  public void onApplicationEvent(DatabaseOpenedEvent event) {
    lock.lock();

    try {
      Install install = installs.createIfMissing(SetupStep.TOKEN.name(), clock.instant());
      boolean bound = done(install, SetupStep.MASTER_KEY);

      if (bound) {
        checkBoundKey(install);
      }

      if (install.state() == InstallState.SETUP && token == null) {
        sharedToken();
      }

      LoadedKey key = loadedKey;

      if (!bound && key != null) {
        LOG.warn(
            "The master key {} (from {}) is bound to this install at the master key step. {}",
            key.key().id(),
            key.source(),
            MASTER_KEY_WARNING);
      }
    } finally {
      lock.unlock();
    }
  }

  @Override
  public SetupStatus status(boolean setupSession) {
    Map<SetupStep, StepState> steps = new EnumMap<>(SetupStep.class);

    if (!database.isOpen()) {
      for (SetupStep step : SetupStep.values()) {
        steps.put(step, StepState.TODO);
      }

      steps.put(SetupStep.TOKEN, setupSession ? StepState.DONE : StepState.TODO);
      return new SetupStatus(
          InstallState.SETUP, SetupStatus.order(), steps, blocked().orElse(null));
    }

    Install install = install();
    InstallState state = install.state();

    for (SetupStep step : SetupStep.values()) {
      steps.put(step, state == InstallState.SETUP ? StepState.TODO : StepState.DONE);
    }

    // Setup mode ended: every step is done, the first cluster added or not.
    if (state != InstallState.SETUP) {
      return new SetupStatus(state, SetupStatus.order(), steps, keyBlocked);
    }

    boolean verification = registration.localEmailVerificationRequired();

    // Done for every browser once the token opened a session anywhere: another browser then
    // meets 403 at the steps until it opens its own.
    steps.put(
        SetupStep.TOKEN,
        setupSession || install.setupStartedAt().isPresent() ? StepState.DONE : StepState.TODO);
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
        recovery.clearAdminsByDefault().value().isPresent() ? StepState.DONE : StepState.TODO);
    steps.put(
        SetupStep.UNLOCK,
        first.isPresent() && unlockMethods.hasUnlockMethod(first.get())
            ? StepState.DONE
            : StepState.TODO);
    return new SetupStatus(state, SetupStatus.order(), steps, keyBlocked);
  }

  @Override
  public boolean addsFirstCluster(long userId) {
    return state() == InstallState.CLUSTER && firstUserId().map(id -> id == userId).orElse(false);
  }

  @Override
  public Optional<Long> firstUserId() {
    return database.isOpen() ? install().firstUserId() : Optional.empty();
  }

  @Override
  public InstallState state() {
    return database.isOpen() ? install().state() : InstallState.SETUP;
  }

  @Override
  public boolean setupModeEnded() {
    return state() != InstallState.SETUP;
  }

  @Override
  public TokenCheck checkToken(String input, String client) {
    LogToken current = token;

    if (current == null || state() != InstallState.SETUP) {
      return TokenCheck.SETUP_DONE;
    }

    if (!limiter.allowed(client)) {
      record(
          AuditEvent.builder("setup.session", AuditOutcome.DENIED)
              .client(client)
              .error("too many wrong setup tokens")
              .build());
      return TokenCheck.LIMITED;
    }

    if (current.matches(input)) {
      tokenAccepted(client);
      return TokenCheck.ACCEPTED;
    }

    limiter.failed(client);
    LOG.warn("A wrong setup token came from {}", client);
    record(
        AuditEvent.builder("setup.session", AuditOutcome.FAILED)
            .client(client)
            .error("wrong setup token")
            .build());
    return TokenCheck.REFUSED;
  }

  @Override
  public Optional<PublicUrl> publicUrl() {
    String value = ui.publicUrl();
    return value == null || value.isBlank()
        ? Optional.empty()
        : Optional.of(PublicUrl.parse(value));
  }

  @Override
  public Optional<Blocked> blocked() {
    if (database.isOpen()) {
      return Optional.ofNullable(keyBlocked);
    }

    return database
        .retrying()
        .map(e -> Blocked.of(e.reason()))
        .or(() -> Optional.ofNullable(startBlocked));
  }

  @Override
  public MasterKeyStep masterKey() {
    LoadedKey key = loadedKey;
    boolean bound = database.isOpen() && done(install(), SetupStep.MASTER_KEY);
    return new MasterKeyStep(key == null ? null : key.key().id(), bound);
  }

  @Override
  public void confirmMasterKey(boolean keyStored) {
    lock.lock();

    try {
      requireDatabase();
      requireSetupMode();

      if (done(install(), SetupStep.MASTER_KEY)) {
        throw new SetupException(SetupException.Reason.ALREADY_DONE, "the master key step is done");
      }

      LoadedKey key = loadedKey;

      if (key == null) {
        throw new SetupException(
            SetupException.Reason.OUT_OF_ORDER,
            "the master key given cannot be used: "
                + keyProblem
                + " (fix the variable the config file names and restart)");
      }

      if (!keyStored) {
        throw new SetupException(
            SetupException.Reason.INVALID,
            "confirm that a copy of the master key is kept outside this server"
                + " (keyStored: true)");
      }

      completeMasterKey(key);
    } finally {
      lock.unlock();
    }
  }

  @Override
  public Environment environment() {
    PublicUrl url = publicUrl().orElseThrow();
    TlsCertificate certificate = tls.material().map(m -> m.describe(clock.instant())).orElse(null);

    if (certificate != null && !certificate.covers(url.relyingPartyId())) {
      certificate = certificate.withWarning(TlsWarning.NOT_IN_CERTIFICATE);
    }

    LoadedKey key = loadedKey;
    return Environment.builder()
        .served(configFile.path().toString(), url, tls.port())
        .certificate(certificate)
        .database(database.isOpen() ? database.server() : null)
        .masterKeyId(key == null ? null : key.key().id())
        .build();
  }

  @Override
  public void requireStepOpen(SetupStep step) {
    if (step.atOrBefore(SetupStep.MASTER_KEY) || step == SetupStep.UNLOCK) {
      throw new IllegalArgumentException("not a step checked here: " + step.id());
    }

    requireSetupMode();
    SetupStatus status = status(true);

    for (SetupStep before : status.before(step)) {
      if (status.state(before) == StepState.TODO) {
        throw new SetupException(
            SetupException.Reason.OUT_OF_ORDER, "do the step " + before.id() + " first");
      }
    }
  }

  @Override
  public void requireStepsDone() {
    requireSetupMode();
    Optional<SetupStep> next = status(true).next();

    if (next.isPresent()) {
      throw new SetupException(
          SetupException.Reason.OUT_OF_ORDER, "do the step " + next.get().id() + " first");
    }
  }

  @Override
  public void endSetupMode(long userId) {
    lock.lock();

    try {
      requireStepsDone();

      if (!firstUserId().map(id -> id == userId).orElse(false)) {
        throw new RefusedException(
            RefusedException.Reason.STATE, "only the first account ends setup mode");
      }

      // Another instance may have ended it since the check.
      if (!installs.endSetupMode()) {
        throw modeEnded();
      }

      token = null;
      audit.record(
          AuditEvent.builder("setup.finish", AuditOutcome.OK)
              .userId(userId)
              .target(Long.toString(userId))
              .build());
      LOG.info("Setup mode ended: the setup token is void");
    } finally {
      lock.unlock();
    }
  }

  @Override
  public void clusterAdded(long userId, Cluster cluster) {
    Install install = install();

    if (install.state() != InstallState.CLUSTER
        || !install.firstUserId().map(id -> id == userId).orElse(false)) {
      return;
    }

    // False when another request closed the gate since the read: nothing more to do.
    if (!installs.finish()) {
      return;
    }

    audit.record(
        AuditEvent.builder("setup.first-cluster", AuditOutcome.OK)
            .userId(userId)
            .target(Long.toString(cluster.id()))
            .clusterId(cluster.id())
            .detail("mode", cluster.mode().id())
            .build());
    LOG.info("Setup is finished: the first cluster is added ({})", cluster.id());
  }

  /**
   * Whether the first account still has to confirm its address: verification is required, it has a
   * local account, and no confirmed address.
   */
  private boolean mustConfirm(long userId, boolean verification) {
    if (!verification || users.localEmail(userId).isEmpty()) {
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

  private void completeMasterKey(LoadedKey loaded) {
    MasterKey key = loaded.key();
    keyring.use(key);
    String check = Base64.getEncoder().encodeToString(keyring.seal(KEY_CHECK, KEY_CHECK_CONTEXT));
    installs.masterKey(SetupStep.MASTER_KEY.name(), key.id(), check);
    LOG.info("Master key bound to this install: {} (from {})", key.id(), loaded.source());
    audit.record(
        AuditEvent.builder("setup.master-key", AuditOutcome.OK)
            .detail("key-id", key.id())
            .detail("source", loaded.source())
            .build());
  }

  /**
   * Once the database is open on an install whose key is bound: the key given must open the stored
   * check value, or the UI is blocked (it starts, and serves only {@code GET /api/setup}).
   */
  private void checkBoundKey(Install install) {
    String expected = install.masterKeyId().orElse("?");
    LoadedKey loaded = loadedKey;

    if (loaded == null) {
      keyBlocked = Blocked.MASTER_KEY_INVALID;
      LOG.error(
          "Blocked: this install's master key ({}) is not usable: {}. Set it as before and"
              + " restart.",
          expected,
          keyProblem);
      return;
    }

    byte[] sealed = Base64.getDecoder().decode(install.keyCheck().orElse(""));
    keyring.use(loaded.key());

    try {
      byte[] opened = keyring.open(sealed, KEY_CHECK_CONTEXT);

      if (!MessageDigest.isEqual(opened, KEY_CHECK)) {
        throw new CryptoException("the key check value is wrong");
      }
    } catch (CryptoException e) {
      keyring.use(null);
      keyBlocked = Blocked.MASTER_KEY_WRONG;
      LOG.error(
          "Blocked: the master key {} (from {}) is not the one this install was set up with ({})."
              + " {} Set the right key and restart.",
          loaded.key().id(),
          loaded.source(),
          expected,
          e.getMessage());
      return;
    }

    keyBlocked = null;
    LOG.info("Master key checked: {} (from {})", loaded.key().id(), loaded.source());
  }

  /** At start: the key the config file names; a bad one is kept as a problem, not fatal. */
  private void loadGivenKey() {
    Optional<String> given = masterKeySource.given();

    if (given.isEmpty()) {
      keyProblem = "no master key is given";
      return;
    }

    String variable = configFile.variable(VariableSetting.MASTER_KEY).orElse(null);

    try {
      loadedKey = load(variable, given.get());
    } catch (CryptoException e) {
      keyProblem = e.getMessage();
      LOG.warn("The master key given cannot be used: {}", e.getMessage());
    }
  }

  private LoadedKey load(String variable, String value) {
    MasterKey key = masterKeySource.load(variable, value);
    return new LoadedKey(key, masterKeySource.describe(variable, value));
  }

  /**
   * The token every instance shares: the stored one, or a new one when this instance is the first
   * to start in setup mode. Printed by every instance, so any one's log has it.
   */
  private void sharedToken() {
    String text = installs.setupToken(LogToken.newText(random));
    token = LogToken.of(text);
    LOG.info("Setup is not finished. Setup token: {} (valid until setup finishes)", text);
  }

  private void tokenAccepted(String client) {
    if (database.isOpen()) {
      installs.setupStarted(clock.instant());
      audit.record(AuditEvent.builder("setup.session", AuditOutcome.OK).client(client).build());
    }
  }

  /** Audits when the database is open; before, the log alone tells. */
  private void record(AuditEvent event) {
    if (database.isOpen()) {
      audit.record(event);
    }
  }

  private void requireDatabase() {
    if (!database.isOpen()) {
      throw new SetupException(
          SetupException.Reason.OUT_OF_ORDER, "the database is not open yet (see the log)");
    }
  }

  private Install install() {
    return installs
        .find()
        .orElseThrow(() -> new IllegalStateException("the install row is missing"));
  }

  /** Every step is taken in setup mode only. */
  private void requireSetupMode() {
    if (state() != InstallState.SETUP) {
      throw modeEnded();
    }
  }

  private static SetupException modeEnded() {
    return new SetupException(SetupException.Reason.ALREADY_DONE, "setup mode ended");
  }

  private static boolean done(Install install, SetupStep step) {
    return install.state() == InstallState.DONE || step.atOrBefore(stepDone(install));
  }

  /**
   * The last step done. An earlier build's steps since removed read as the step before them: its
   * public URL step came after the master key, its database step after the token, its cluster step
   * after unlock.
   */
  private static SetupStep stepDone(Install install) {
    return switch (install.stepDone()) {
      case "PUBLIC_URL" -> SetupStep.MASTER_KEY;
      case "DATABASE" -> SetupStep.TOKEN;
      case "CLUSTER" -> SetupStep.UNLOCK;
      default -> SetupStep.valueOf(install.stepDone());
    };
  }

  /** A master key loaded, and where from. */
  private static final class LoadedKey {

    private final MasterKey key;
    private final String source;

    LoadedKey(MasterKey key, String source) {
      this.key = key;
      this.source = source;
    }

    MasterKey key() {
      return key;
    }

    String source() {
      return source;
    }
  }
}
