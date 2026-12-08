package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.ConfigFile;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.DatabaseConfiguration;
import com.ratchetrelay.ui.config.EnvironmentVariables;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.config.Tls;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.crypto.MasterKey;
import com.ratchetrelay.ui.crypto.MasterKeySource;
import com.ratchetrelay.ui.event.DatabaseOpenedEvent;
import com.ratchetrelay.ui.exception.CryptoException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SetupException;
import com.ratchetrelay.ui.exception.TlsException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.setup.Blocked;
import com.ratchetrelay.ui.model.setup.ConfigFileState;
import com.ratchetrelay.ui.model.setup.DatabaseConfig;
import com.ratchetrelay.ui.model.setup.DatabaseStep;
import com.ratchetrelay.ui.model.setup.Install;
import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.model.setup.MasterKeyStep;
import com.ratchetrelay.ui.model.setup.PlainSetting;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.setup.PublicUrlWarning;
import com.ratchetrelay.ui.model.setup.SetupStatus;
import com.ratchetrelay.ui.model.setup.SetupStep;
import com.ratchetrelay.ui.model.setup.StepState;
import com.ratchetrelay.ui.model.setup.TlsCertificate;
import com.ratchetrelay.ui.model.setup.TlsStep;
import com.ratchetrelay.ui.model.setup.TlsSwitch;
import com.ratchetrelay.ui.model.setup.TokenCheck;
import com.ratchetrelay.ui.model.setup.VariableSetting;
import com.ratchetrelay.ui.model.setup.VariableSource;
import com.ratchetrelay.ui.model.setup.VariableState;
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
import com.ratchetrelay.ui.support.SecretReference;
import com.ratchetrelay.ui.support.TlsMaterial;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationListener;
import org.springframework.core.Ordered;

/**
 * The {@link SetupService}. At start (before the web server opens) it loads the master key when one
 * is given (a bad one is remembered, not fatal), then opens the database when its settings are in
 * force (retried in the background while it cannot be opened: the UI is then blocked, and prints no
 * token), or prints a setup token for the wizard when they are not. When the database opens (at
 * start, or by the database step) it makes the install row, checks the key bound at the master key
 * step (a missing or different key blocks the UI), and prints a token while setup is not finished.
 * Before the database is open, setup state lives in memory. A TLS certificate in force at start
 * that cannot be served ({@link Tls}) blocks the UI too, and no token is printed then. The TLS
 * step's switch to HTTPS prints a new token; the token step is then to do again.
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
  private final EnvironmentVariables variables;
  private final ConfigFile configFile;
  private final Tls tls;
  private final ReentrantLock lock = new ReentrantLock();

  private volatile LogToken token;
  private volatile Instant tokenAcceptedAt;
  private volatile String tokenClient;
  private volatile Blocked startBlocked;
  private volatile Blocked keyBlocked;
  private volatile LoadedKey loadedKey;
  private volatile String keyProblem;
  private volatile Instant httpsSince;
  private volatile Integer switchPort;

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
   * @param variables the environment variables the steps name
   * @param configFile the config file the steps write
   * @param tls how the app serves (the TLS step)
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
      EnvironmentVariables variables,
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
    this.variables = variables;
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

      if (config.isEmpty()) {
        List<String> missing = missingDatabaseVariables();

        if (!missing.isEmpty()) {
          startBlocked = Blocked.DATABASE_NOT_SET;
          LOG.error(
              "The database is not fully set: {} hold nothing. Set them and restart.",
              String.join(", ", missing));
          return;
        }

        LOG.info("No database is set yet: the setup wizard's database step names it");
        newToken();
        return;
      }

      database.openOrRetry(config.get(), ui.db().retry());
    } finally {
      lock.unlock();
    }
  }

  /**
   * The database settings that hold nothing, when the database is meant to be set: the config file
   * names its variables, or some of the URL, user and password are given. Empty when nothing is
   * given at all: a first install.
   *
   * @return each missing setting as its variable's name (or its property's), never a value
   */
  private List<String> missingDatabaseVariables() {
    RatchetUiConfiguration.Db db = ui.db();
    Map<VariableSetting, String> given = new EnumMap<>(VariableSetting.class);
    given.put(VariableSetting.DB_URL, db.url());
    given.put(VariableSetting.DB_USERNAME, db.username());
    given.put(VariableSetting.DB_PASSWORD, db.password());
    boolean named = given.keySet().stream().anyMatch(s -> configFile.variable(s).isPresent());
    boolean someGiven = given.values().stream().anyMatch(SetupServiceImpl::isGiven);
    List<String> missing = new ArrayList<>();

    for (Map.Entry<VariableSetting, String> e : given.entrySet()) {
      // A database without a password is allowed when the file does not name one.
      boolean optional =
          e.getKey() == VariableSetting.DB_PASSWORD && configFile.variable(e.getKey()).isEmpty();

      if (!isGiven(e.getValue()) && !optional) {
        missing.add(configFile.variable(e.getKey()).orElse(e.getKey().defaultVariable()));
      }
    }

    return named || someGiven ? missing : List.of();
  }

  private static boolean isGiven(String value) {
    return value != null && !value.isBlank();
  }

  /** The database opened, at start or by the database step. */
  @Override
  public void onApplicationEvent(DatabaseOpenedEvent event) {
    lock.lock();

    try {
      Install install = installs.createIfMissing(SetupStep.DATABASE.name(), clock.instant());
      Instant accepted = tokenAcceptedAt;

      if (accepted != null && install.state() == InstallState.SETUP) {
        installs.setupStarted(accepted);
        audit.record(
            AuditEvent.builder("setup.session", AuditOutcome.OK).client(tokenClient).build());
      }

      boolean bound = done(install, SetupStep.MASTER_KEY);

      if (bound) {
        checkBoundKey(install);
      }

      if (install.state() == InstallState.SETUP && token == null) {
        newToken();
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

      boolean tokenDone = setupSession || tokenAcceptedAt != null;
      steps.put(SetupStep.TOKEN, tokenDone ? StepState.DONE : StepState.TODO);
      steps.put(SetupStep.TLS, tlsState());
      return new SetupStatus(
          InstallState.SETUP, SetupStatus.order(false), steps, blocked().orElse(null));
    }

    Install install = install();
    InstallState state = install.state();

    for (SetupStep step : SetupStep.values()) {
      steps.put(step, state == InstallState.SETUP ? StepState.TODO : StepState.DONE);
    }

    if (state == InstallState.DONE) {
      return new SetupStatus(state, SetupStatus.order(false), steps, blocked().orElse(null));
    }

    boolean verification = registration.localEmailVerificationRequired();

    // Setup mode ended: every step before the cluster step is done.
    if (state == InstallState.CLUSTER) {
      steps.put(SetupStep.CLUSTER, StepState.TODO);
      return new SetupStatus(state, SetupStatus.order(verification), steps, blocked().orElse(null));
    }

    // Done for every browser once the token opened a session anywhere: another browser then
    // meets 403 at the steps until it opens its own. After the switch to HTTPS, only a session
    // opened since counts.
    boolean opened =
        httpsSince == null ? install.setupStartedAt().isPresent() : tokenAcceptedAt != null;
    steps.put(SetupStep.TOKEN, setupSession || opened ? StepState.DONE : StepState.TODO);
    steps.put(SetupStep.TLS, tlsState());
    steps.put(
        SetupStep.DATABASE,
        configFile.variable(VariableSetting.DB_URL).isPresent()
            ? StepState.DONE
            : StepState.PRESET);
    steps.put(
        SetupStep.MASTER_KEY,
        done(install, SetupStep.MASTER_KEY) ? StepState.DONE : StepState.TODO);
    steps.put(
        SetupStep.PUBLIC_URL,
        publicUrlPreset().isPresent()
            ? StepState.PRESET
            : install.publicUrl().isPresent() ? StepState.DONE : StepState.TODO);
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
    return new SetupStatus(state, SetupStatus.order(verification), steps, blocked().orElse(null));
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
  public boolean isDone() {
    return state() == InstallState.DONE;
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
    Optional<String> stored = database.isOpen() ? install().publicUrl() : Optional.<String>empty();
    return publicUrlPreset().or(() -> stored).map(PublicUrl::parse);
  }

  @Override
  public PublicUrl setPublicUrl(String url) {
    lock.lock();

    try {
      requireDatabase();
      requireSetupMode();

      if (publicUrlPreset().isPresent()) {
        throw new SetupException(
            SetupException.Reason.PRESET,
            "the public URL is set by ratchet.ui.public-url (RATCHET_UI_PUBLIC_URL)");
      }

      Install install = install();

      if (!done(install, SetupStep.MASTER_KEY)) {
        throw new SetupException(
            SetupException.Reason.OUT_OF_ORDER, "bind the master key first (step masterKey)");
      }

      if (install.firstUserId().isPresent()) {
        throw new SetupException(
            SetupException.Reason.ALREADY_DONE,
            "the public URL is fixed once the first account exists");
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
  public Optional<Blocked> blocked() {
    Optional<Blocked> tlsBlocked = tls.blocked();

    if (tlsBlocked.isPresent()) {
      return tlsBlocked;
    }

    if (database.isOpen()) {
      return Optional.ofNullable(keyBlocked);
    }

    return database
        .retrying()
        .map(e -> Blocked.of(e.reason()))
        .or(() -> Optional.ofNullable(startBlocked));
  }

  @Override
  public boolean isDatabaseOpen() {
    return database.isOpen();
  }

  @Override
  public List<PublicUrlWarning> publicUrlWarnings(PublicUrl url) {
    Optional<TlsMaterial> served = tls.serving() ? tls.material() : Optional.empty();

    if (served.isPresent()
        && !served.get().describe(clock.instant()).covers(url.relyingPartyId())) {
      return List.of(PublicUrlWarning.NOT_IN_CERTIFICATE);
    }

    return List.of();
  }

  @Override
  public boolean tlsPending() {
    return tls.choice().isEmpty() && state() == InstallState.SETUP;
  }

  @Override
  public TlsStep tls() {
    RatchetUiConfiguration.Tls given = ui.tls();
    TlsCertificate checked = tls.material().map(m -> m.describe(clock.instant())).orElse(null);
    return TlsStep.builder()
        .choice(tls.choice().orElse(null))
        .variables(
            variable(VariableSetting.TLS_CERTIFICATE, given.certificate()),
            variable(VariableSetting.TLS_KEY, given.key()))
        .port(switchPort != null ? switchPort : tls.port(), ui.portPreset())
        .serving(tls.serving())
        .switchState(tls.switchState())
        .checked(checked)
        .build();
  }

  @Override
  public TlsStep useHttps(String certificateVariable, String keyVariable, Integer port) {
    lock.lock();

    try {
      requireTlsOpen();
      Map<VariableSetting, String> named = new LinkedHashMap<>();
      named.put(VariableSetting.TLS_CERTIFICATE, certificateVariable);
      named.put(VariableSetting.TLS_KEY, keyVariable);
      Map<VariableSetting, String> values = values(named);
      int target = port(port);
      TlsMaterial material = material(named, values);
      Map<PlainSetting, String> plain = new EnumMap<>(PlainSetting.class);
      plain.put(PlainSetting.TLS_ENABLED, "true");

      if (port != null) {
        plain.put(PlainSetting.SERVER_PORT, Integer.toString(target));
      }

      boolean written = configFile.update(named, plain).isEmpty();
      record(
          AuditEvent.builder("setup.tls", AuditOutcome.OK)
              .detail("choice", "https")
              .detail("variables", String.join(",", named.values()))
              .detail("port", Integer.toString(target))
              .detail("config-file", written ? "written" : "not written")
              .build());
      LOG.info("The TLS step checked {}: switching to HTTPS on port {}", material, target);
      switchPort = target;
      tls.switchToHttps(material, target, this::httpsStarted);
      return tls();
    } finally {
      lock.unlock();
    }
  }

  @Override
  public TlsStep useHttp() {
    lock.lock();

    try {
      requireTlsOpen();
      boolean written =
          configFile.update(Map.of(), Map.of(PlainSetting.TLS_ENABLED, "false")).isEmpty();
      tls.chooseHttp();
      record(
          AuditEvent.builder("setup.tls", AuditOutcome.OK)
              .detail("choice", "http")
              .detail("config-file", written ? "written" : "not written")
              .build());
      LOG.info("The TLS step chose plain HTTP: HTTPS ends before this app, or nowhere");
      return tls();
    } finally {
      lock.unlock();
    }
  }

  /**
   * The TLS step takes a choice: setup mode, not on HTTPS nor switching, not set above the file.
   */
  private void requireTlsOpen() {
    requireSetupMode();

    if (tls.serving() || tls.switchState() == TlsSwitch.SWITCHING) {
      throw new SetupException(
          SetupException.Reason.ALREADY_DONE, "this app serves HTTPS, or is switching to it");
    }

    if (tlsPreset()) {
      throw new SetupException(
          SetupException.Reason.PRESET,
          "TLS is set above the config file (RATCHET_UI_TLS_ENABLED, RATCHET_UI_TLS_CERTIFICATE"
              + " and RATCHET_UI_TLS_KEY, or properties)");
    }
  }

  /** The port to switch to: the one served now, or a valid other one not set above the file. */
  private int port(Integer port) {
    int current = tls.port();

    if (port == null) {
      return current;
    }

    if (port < 1 || port > 65535 || port == tls.managementPort()) {
      throw new SetupException(
          SetupException.Reason.INVALID_PORT,
          "the port must be 1 to 65535, and not the management port " + tls.managementPort());
    }

    if (ui.portPreset() && port != current) {
      throw new SetupException(
          SetupException.Reason.PRESET,
          "the port is set above the config file (SERVER_PORT, or a flag): it stays " + current);
    }

    return port;
  }

  private TlsMaterial material(
      Map<VariableSetting, String> named, Map<VariableSetting, String> values) {
    try {
      TlsMaterial material =
          TlsMaterial.load(
              named.get(VariableSetting.TLS_CERTIFICATE),
              values.get(VariableSetting.TLS_CERTIFICATE),
              named.get(VariableSetting.TLS_KEY),
              values.get(VariableSetting.TLS_KEY));
      material.checkDates(clock.instant());
      return material;
    } catch (TlsException e) {
      throw new SetupException(SetupException.Reason.valueOf(e.reason().name()), e.getMessage());
    }
  }

  /**
   * Run by the switch to HTTPS once every session ended, before HTTPS answers: the token step is to
   * do again, with a new token (the first crossed plain HTTP).
   */
  private void httpsStarted() {
    lock.lock();

    try {
      httpsSince = clock.instant();
      tokenAcceptedAt = null;
      tokenClient = null;
      switchPort = null;

      if (state() == InstallState.SETUP) {
        newToken();
      }
    } finally {
      lock.unlock();
    }
  }

  /**
   * The TLS step's state: preset when TLS is set above the config file, done once a choice is in
   * force (HTTPS served, or HTTP), to do before.
   */
  private StepState tlsState() {
    if (tlsPreset()) {
      return StepState.PRESET;
    }

    return tls.choice().isPresent() ? StepState.DONE : StepState.TODO;
  }

  /**
   * Whether TLS is set above the config file: off by a variable or a property (not the file), or
   * the certificate from the default variable or a property.
   */
  private boolean tlsPreset() {
    RatchetUiConfiguration.Tls given = ui.tls();
    boolean offInFile =
        configFile.value(PlainSetting.TLS_ENABLED).filter("false"::equals).isPresent();

    if (Boolean.FALSE.equals(given.enabled()) && !offInFile) {
      return true;
    }

    VariableSource source = variable(VariableSetting.TLS_CERTIFICATE, given.certificate()).source();
    return source == VariableSource.DEFAULT || source == VariableSource.PROPERTY;
  }

  @Override
  public DatabaseStep database() {
    RatchetUiConfiguration.Db db = ui.db();
    return new DatabaseStep(
        variable(VariableSetting.DB_URL, db.url()),
        variable(VariableSetting.DB_USERNAME, db.username()),
        variable(VariableSetting.DB_PASSWORD, db.password()),
        database.isOpen() ? database.server() : null);
  }

  @Override
  public DatabaseStep setDatabase(
      String urlVariable, String usernameVariable, String passwordVariable) {
    lock.lock();

    try {
      if (database.isOpen()) {
        throw new SetupException(SetupException.Reason.ALREADY_DONE, "the database is open");
      }

      Map<VariableSetting, String> named = new LinkedHashMap<>();
      named.put(VariableSetting.DB_URL, urlVariable);
      named.put(VariableSetting.DB_USERNAME, usernameVariable);
      named.put(VariableSetting.DB_PASSWORD, passwordVariable);
      Map<VariableSetting, String> values = values(named);
      DatabaseConfig config = databaseConfig(values);
      database.open(config);
      boolean written = configFile.name(named).isEmpty();
      audit.record(
          AuditEvent.builder("setup.database", AuditOutcome.OK)
              .detail("server", database.server().toString())
              .detail("variables", String.join(",", named.values()))
              .detail("config-file", written ? "written" : "not written")
              .build());
      return database();
    } finally {
      lock.unlock();
    }
  }

  @Override
  public MasterKeyStep masterKey() {
    LoadedKey key = loadedKey;
    VariableState variable =
        key != null && key.named()
            ? new VariableState(key.variable(), true, VariableSource.FILE)
            : variable(VariableSetting.MASTER_KEY, ui.masterKey());
    boolean bound = database.isOpen() && done(install(), SetupStep.MASTER_KEY);
    return new MasterKeyStep(
        variable, key == null ? null : key.key().id(), key == null ? null : key.file(), bound);
  }

  @Override
  public MasterKeyStep useMasterKey(String variable) {
    lock.lock();

    try {
      requireDatabase();
      requireSetupMode();

      if (done(install(), SetupStep.MASTER_KEY)) {
        throw new SetupException(SetupException.Reason.ALREADY_DONE, "the master key is bound");
      }

      String value =
          values(Map.of(VariableSetting.MASTER_KEY, variable)).get(VariableSetting.MASTER_KEY);

      try {
        loadedKey = load(variable, value, true);
        keyProblem = null;
      } catch (CryptoException e) {
        throw new SetupException(SetupException.Reason.INVALID_KEY, e.getMessage());
      }

      LOG.info("Master key {} loaded from {}", loadedKey.key().id(), loadedKey.source());
      return masterKey();
    } finally {
      lock.unlock();
    }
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
            keyProblem == null
                ? "name the variable holding the master key first"
                : "the master key given cannot be used: " + keyProblem);
      }

      if (!keyStored) {
        throw new SetupException(
            SetupException.Reason.INVALID,
            "confirm that a copy of the master key is kept outside this server"
                + " (keyStored: true)");
      }

      completeMasterKey(key);

      if (key.named()) {
        configFile.name(Map.of(VariableSetting.MASTER_KEY, key.variable()));
      }
    } finally {
      lock.unlock();
    }
  }

  @Override
  public ConfigFileState configFile() {
    return new ConfigFileState(
        configFile.path().toString(),
        configFile.notWritten().orElse(null),
        configFile.deployed(),
        configFile.text());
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
  public void endSetupMode(long userId) {
    lock.lock();

    try {
      requireStepOpen(SetupStep.CLUSTER);

      if (!configFile.deployed()) {
        throw new SetupException(
            SetupException.Reason.CONFIG_FILE_NOT_DEPLOYED,
            "the config file "
                + configFile.path()
                + " does not hold what the wizard took yet: deploy it (GET /api/setup/config-file),"
                + " or the next start forgets it");
      }

      if (!firstUserId().map(id -> id == userId).orElse(false)) {
        throw new RefusedException(
            RefusedException.Reason.STATE, "only the first account ends setup mode");
      }

      // Another instance may have ended it since the check.
      if (!installs.endSetupMode()) {
        throw setupModeEnded();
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
      keyBlocked = keyProblem == null ? Blocked.MASTER_KEY_MISSING : Blocked.MASTER_KEY_INVALID;
      LOG.error(
          "Blocked: this install's master key ({}) is {}. Set it as before and restart.",
          expected,
          keyProblem == null ? "not given" : "not usable: " + keyProblem);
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

  /** At start: the key given, if any; a bad one is kept as a problem, not fatal. */
  private void loadGivenKey() {
    Optional<String> given = masterKeySource.given();

    if (given.isEmpty()) {
      return;
    }

    String variable = variable(VariableSetting.MASTER_KEY, given.get()).name().orElse(null);

    try {
      loadedKey = load(variable, given.get(), false);
    } catch (CryptoException e) {
      keyProblem = e.getMessage();
      LOG.warn("The master key given cannot be used: {}", e.getMessage());
    }
  }

  private LoadedKey load(String variable, String value, boolean named) {
    MasterKey key = masterKeySource.load(variable, value);
    String file = null;

    if (SecretReference.isFile(value)) {
      file =
          SecretReference.path(variable == null ? "ratchet.ui.master-key" : variable, value.strip())
              .toString();
    }

    return new LoadedKey(key, variable, named, masterKeySource.describe(variable, value), file);
  }

  /** A new setup token, printed; none while blocked (only {@code GET /api/setup} answers). */
  private void newToken() {
    if (tls.blocked().isPresent()) {
      return;
    }

    String text = LogToken.newText(random);
    token = LogToken.of(text);
    String plain = tls.choice().isEmpty() ? " This app serves plain HTTP until the TLS step." : "";
    LOG.info(
        "Setup is not finished. Setup token: {} (valid until setup finishes, the switch to HTTPS"
            + " or the next restart).{}",
        text,
        plain);
  }

  /** Recorded at once when the database is open, else when it opens. */
  private void tokenAccepted(String client) {
    Instant now = clock.instant();
    tokenAcceptedAt = now;
    tokenClient = client;

    if (database.isOpen()) {
      installs.setupStarted(now);
      audit.record(AuditEvent.builder("setup.session", AuditOutcome.OK).client(client).build());
    }
  }

  /** Audits when the database is open; before, the log alone tells. */
  private void record(AuditEvent event) {
    if (database.isOpen()) {
      audit.record(event);
    }
  }

  /**
   * A setting as the wizard shows it: the default variable first (it wins over the file), then the
   * variable the file names, then a property.
   */
  private VariableState variable(VariableSetting setting, String bound) {
    if (variables.value(setting.defaultVariable()).isPresent()) {
      return new VariableState(setting.defaultVariable(), true, VariableSource.DEFAULT);
    }

    Optional<String> named = configFile.variable(setting);

    if (named.isPresent()) {
      return new VariableState(
          named.get(), variables.value(named.get()).isPresent(), VariableSource.FILE);
    }

    if (bound != null && !bound.isBlank()) {
      return new VariableState(null, true, VariableSource.PROPERTY);
    }

    return new VariableState(null, false, VariableSource.NONE);
  }

  /** The values of named variables: every name valid, every variable set. */
  private Map<VariableSetting, String> values(Map<VariableSetting, String> named) {
    for (String name : named.values()) {
      if (!EnvironmentVariables.isValidName(name)) {
        throw new SetupException(
            SetupException.Reason.INVALID_NAME,
            "not a variable name: letters, digits and _, not starting with a digit");
      }
    }

    Map<VariableSetting, String> values = new EnumMap<>(VariableSetting.class);
    List<String> missing = new ArrayList<>();

    for (Map.Entry<VariableSetting, String> e : named.entrySet()) {
      Optional<String> value = variables.value(e.getValue());

      if (value.isEmpty()) {
        missing.add(e.getValue());
      } else {
        values.put(e.getKey(), value.get());
      }
    }

    if (!missing.isEmpty()) {
      throw new SetupException(
          SetupException.Reason.NOT_SET,
          "not set in this process's environment: "
              + String.join(", ", missing)
              + " (set them where the UI runs, restart it, and check again)");
    }

    return values;
  }

  private static DatabaseConfig databaseConfig(Map<VariableSetting, String> values) {
    try {
      return DatabaseConfiguration.config(
              values.get(VariableSetting.DB_URL),
              values.get(VariableSetting.DB_USERNAME),
              values.get(VariableSetting.DB_PASSWORD))
          .orElseThrow();
    } catch (IllegalArgumentException e) {
      throw new SetupException(SetupException.Reason.INVALID, e.getMessage());
    }
  }

  private void requireDatabase() {
    if (!database.isOpen()) {
      throw new SetupException(
          SetupException.Reason.OUT_OF_ORDER, "open the database first (step database)");
    }
  }

  private Optional<String> publicUrlPreset() {
    String value = ui.publicUrl();
    return value == null || value.isBlank() ? Optional.empty() : Optional.of(value.strip());
  }

  private Install install() {
    return installs
        .find()
        .orElseThrow(() -> new IllegalStateException("the install row is missing"));
  }

  /** Every step but the cluster step is taken in setup mode only. */
  private void requireSetupMode() {
    if (state() != InstallState.SETUP) {
      throw setupModeEnded();
    }
  }

  private static SetupException setupModeEnded() {
    return new SetupException(SetupException.Reason.ALREADY_DONE, "setup mode ended");
  }

  private static boolean done(Install install, SetupStep step) {
    return install.state() == InstallState.DONE
        || step.atOrBefore(SetupStep.valueOf(install.stepDone()));
  }

  /** A master key loaded, where from, and whether the wizard named its variable. */
  private static final class LoadedKey {

    private final MasterKey key;
    private final String variable;
    private final boolean named;
    private final String source;
    private final String file;

    LoadedKey(MasterKey key, String variable, boolean named, String source, String file) {
      this.key = key;
      this.variable = variable;
      this.named = named;
      this.source = source;
      this.file = file;
    }

    MasterKey key() {
      return key;
    }

    String variable() {
      return variable;
    }

    boolean named() {
      return named;
    }

    String source() {
      return source;
    }

    String file() {
      return file;
    }
  }
}
