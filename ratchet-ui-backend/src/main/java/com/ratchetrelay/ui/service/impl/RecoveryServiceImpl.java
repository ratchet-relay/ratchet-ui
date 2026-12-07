package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.recovery.RecoveryRun;
import com.ratchetrelay.ui.model.recovery.RecoverySummary;
import com.ratchetrelay.ui.model.recovery.RecoveryTokenCheck;
import com.ratchetrelay.ui.model.setup.Install;
import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.repository.RecoveryRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.RecoveryService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.UserAdminService;
import com.ratchetrelay.ui.support.FailureLimiter;
import com.ratchetrelay.ui.support.LogToken;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;

/**
 * The {@link RecoveryService}: the running run and its token in memory, the runs in {@code
 * recovery_run}.
 */
public final class RecoveryServiceImpl implements RecoveryService, SmartInitializingSingleton {

  private static final Logger LOG = LoggerFactory.getLogger(RecoveryServiceImpl.class);

  private final RatchetUiConfiguration ui;
  private final Database database;
  private final InstallRepository installs;
  private final RecoveryRepository runs;
  private final UserRepository users;
  private final LoginMethodService loginMethods;
  private final RegistrationSettingService registration;
  private final RecoverySettingService settings;
  private final AuditService audit;
  private final Clock clock;
  private final SecureRandom random;
  private final FailureLimiter limiter;
  private final ReentrantLock lock = new ReentrantLock();

  private volatile RecoveryRun running;
  private volatile LogToken token;

  /**
   * @param ui the properties (the switch)
   * @param database the database
   * @param installs the install row (whether setup is finished)
   * @param runs the recovery runs
   * @param users the users (the summary's pending and disabled users)
   * @param loginMethods the login methods (the summary)
   * @param registration the registration settings (the summary)
   * @param settings the recovery setting (whether finishing clears the admins by default)
   * @param audit the audit log
   * @param clock the clock
   * @param random the source of randomness
   */
  public RecoveryServiceImpl(
      RatchetUiConfiguration ui,
      Database database,
      InstallRepository installs,
      RecoveryRepository runs,
      UserRepository users,
      LoginMethodService loginMethods,
      RegistrationSettingService registration,
      RecoverySettingService settings,
      AuditService audit,
      Clock clock,
      SecureRandom random) {
    this.ui = ui;
    this.database = database;
    this.installs = installs;
    this.runs = runs;
    this.users = users;
    this.loginMethods = loginMethods;
    this.registration = registration;
    this.settings = settings;
    this.audit = audit;
    this.clock = clock;
    this.random = random;
    this.limiter = new FailureLimiter(clock, 5, Duration.ofMinutes(1));
  }

  /** Runs at start, before the web server opens: starts recovery when the switch is set. */
  @Override
  public void afterSingletonsInstantiated() {
    if (!ui.recovery().enabled()) {
      return;
    }

    InstallState state = installs.find().map(Install::state).orElse(InstallState.SETUP);

    if (state == InstallState.SETUP) {
      LOG.warn(
          "ratchet.ui.recovery.enabled is set but setup is not finished: no recovery (the setup"
              + " token serves); remove the switch");
      return;
    }

    lock.lock();

    try {
      RecoveryRun run = runs.start(clock.instant());
      String text = LogToken.newText(random);
      token = LogToken.of(text);
      running = run;
      audit.record(
          AuditEvent.builder("recovery.start", AuditOutcome.OK)
              .target(Long.toString(run.id()))
              .build());
      LOG.warn("Recovery mode (run {}): only recovery is served until it finishes", run.id());
      LOG.info("Recovery token: {} (valid until recovery finishes or the next restart)", text);
    } finally {
      lock.unlock();
    }
  }

  @Override
  public boolean isRunning() {
    return running != null;
  }

  @Override
  public Optional<Long> runId() {
    RecoveryRun run = running;
    return run == null ? Optional.empty() : Optional.of(run.id());
  }

  @Override
  public RecoveryTokenCheck checkToken(String input, String client) {
    RecoveryRun run = running;
    LogToken current = token;

    if (run == null || current == null) {
      return RecoveryTokenCheck.NOT_RUNNING;
    }

    String runId = Long.toString(run.id());

    if (!limiter.allowed(client)) {
      audit.record(
          AuditEvent.builder("recovery.session", AuditOutcome.DENIED)
              .client(client)
              .error("too many wrong recovery tokens")
              .detail(AuditService.RECOVERY_RUN, runId)
              .build());
      return RecoveryTokenCheck.LIMITED;
    }

    if (current.matches(input)) {
      audit.record(
          AuditEvent.builder("recovery.session", AuditOutcome.OK)
              .client(client)
              .detail(AuditService.RECOVERY_RUN, runId)
              .build());
      return RecoveryTokenCheck.ACCEPTED;
    }

    limiter.failed(client);
    LOG.warn("A wrong recovery token came from {}", client);
    audit.record(
        AuditEvent.builder("recovery.session", AuditOutcome.FAILED)
            .client(client)
            .error("wrong recovery token")
            .detail(AuditService.RECOVERY_RUN, runId)
            .build());
    return RecoveryTokenCheck.REFUSED;
  }

  @Override
  public RecoverySummary summary() {
    RecoveryRun run = running;

    if (run == null) {
      throw notRecovering();
    }

    return RecoverySummary.builder(run, registration.current())
        .admins(runs.admins())
        .loginMethods(loginMethods.list())
        .pending(
            users.count(UserState.PENDING),
            users.list(UserState.PENDING, null, UserAdminService.PAGE))
        .disabled(
            users.count(UserState.DISABLED),
            users.list(UserState.DISABLED, null, UserAdminService.PAGE))
        .clearAdminsDefault(settings.clearAdminsByDefault().value().orElse(null))
        .build();
  }

  @Override
  public RecoveryRun finish(Boolean clearAdmins, String client) {
    lock.lock();

    try {
      RecoveryRun run = running;

      if (run == null) {
        throw notRecovering();
      }

      boolean clear =
          clearAdmins != null ? clearAdmins : settings.clearAdminsByDefault().value().orElse(false);

      if (clear) {
        throw new RefusedException(
            RefusedException.Reason.STATE,
            "clearing the admins needs a recovery account with a current proof of admin on *;"
                + " finish with clearAdmins false");
      }

      database.inTransaction(() -> recordFinish(run, client));
      running = null;
      token = null;
      LOG.warn(
          "Recovery finished (run {}): the app serves normally. Remove ratchet.ui.recovery.enabled"
              + " (RATCHET_UI_RECOVERY_ENABLED) before the next start, or it starts another"
              + " recovery",
          run.id());
      return runs.find(run.id()).orElseThrow();
    } finally {
      lock.unlock();
    }
  }

  /** The finish's transaction: the run marked finished, and its audit row. */
  private Void recordFinish(RecoveryRun run, String client) {
    if (!runs.finish(run.id(), clock.instant(), client)) {
      throw new IllegalStateException("recovery run " + run.id() + " is gone or finished");
    }

    audit.record(
        AuditEvent.builder("recovery.finish", AuditOutcome.OK)
            .target(Long.toString(run.id()))
            .detail("cleared", "false")
            .build());
    return null;
  }

  private static RefusedException notRecovering() {
    return new RefusedException(
        RefusedException.Reason.NOT_RECOVERING, "recovery is not running on this instance");
  }
}
