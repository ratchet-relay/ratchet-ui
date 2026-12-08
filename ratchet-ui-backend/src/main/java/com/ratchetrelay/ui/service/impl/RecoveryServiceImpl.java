package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.event.CertificateChangedEvent;
import com.ratchetrelay.ui.event.DatabaseOpenedEvent;
import com.ratchetrelay.ui.event.UserSessionsEndedEvent;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.recovery.RecoveryRun;
import com.ratchetrelay.ui.model.recovery.RecoverySummary;
import com.ratchetrelay.ui.model.recovery.RecoveryTokenCheck;
import com.ratchetrelay.ui.model.setup.Install;
import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.repository.RecoveryRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.RecoveryService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.UiAdminService;
import com.ratchetrelay.ui.service.UserAdminService;
import com.ratchetrelay.ui.support.FailureLimiter;
import com.ratchetrelay.ui.support.LogToken;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.ApplicationListener;

/**
 * The {@link RecoveryService}: the running run and its token in memory, the runs in {@code
 * recovery_run}.
 */
public final class RecoveryServiceImpl
    implements RecoveryService, ApplicationListener<DatabaseOpenedEvent> {

  private static final Logger LOG = LoggerFactory.getLogger(RecoveryServiceImpl.class);

  private final RatchetUiConfiguration ui;
  private final Database database;
  private final InstallRepository installs;
  private final RecoveryRepository runs;
  private final UserRepository users;
  private final UserCertRepository certificates;
  private final UiAdminService admins;
  private final LoginMethodService loginMethods;
  private final RegistrationSettingService registration;
  private final RecoverySettingService settings;
  private final AuditService audit;
  private final ApplicationEventPublisher events;
  private final Clock clock;
  private final SecureRandom random;
  private final FailureLimiter limiter;
  private final ReentrantLock lock = new ReentrantLock();

  private volatile RecoveryRun running;
  private volatile LogToken token;

  /**
   * @param ui the properties (the switch)
   * @param database the database
   * @param installs the install row (whether setup is finished, the first account)
   * @param runs the recovery runs
   * @param users the users (the summary's pending and disabled users, the recovery account)
   * @param certificates the users' certificates (clearing the admins)
   * @param admins who is a UI admin (whether the recovery account may clear)
   * @param loginMethods the login methods (the summary)
   * @param registration the registration settings (the summary)
   * @param settings the recovery setting (whether finishing clears the admins by default)
   * @param audit the audit log
   * @param events where the cleared certificates and ended sessions are told
   * @param clock the clock
   * @param random the source of randomness
   */
  public RecoveryServiceImpl(
      RatchetUiConfiguration ui,
      Database database,
      InstallRepository installs,
      RecoveryRepository runs,
      UserRepository users,
      UserCertRepository certificates,
      UiAdminService admins,
      LoginMethodService loginMethods,
      RegistrationSettingService registration,
      RecoverySettingService settings,
      AuditService audit,
      ApplicationEventPublisher events,
      Clock clock,
      SecureRandom random) {
    this.ui = ui;
    this.database = database;
    this.installs = installs;
    this.runs = runs;
    this.users = users;
    this.certificates = certificates;
    this.admins = admins;
    this.loginMethods = loginMethods;
    this.registration = registration;
    this.settings = settings;
    this.audit = audit;
    this.events = events;
    this.clock = clock;
    this.random = random;
    this.limiter = new FailureLimiter(clock, 5, Duration.ofMinutes(1));
  }

  /** Runs when the database opens (at start, or later): starts recovery when the switch is set. */
  @Override
  public void onApplicationEvent(DatabaseOpenedEvent event) {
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
  public void claim(long userId, String client) {
    RecoveryRun run = running;

    if (run == null) {
      throw notRecovering();
    }

    Optional<Long> before = runs.find(run.id()).flatMap(RecoveryRun::claimedUserId);

    if (!runs.claim(run.id(), userId)) {
      throw new RefusedException(
          RefusedException.Reason.STATE,
          "this recovery already has its recovery account: sign in as it");
    }

    UserState was = users.find(userId).map(AppUser::state).orElseThrow();

    if (was != UserState.ACTIVE && !users.activate(userId, was, null, clock.instant())) {
      throw new IllegalStateException("user " + userId + " changed state during the claim");
    }

    String target = Long.toString(run.id());

    if (before.isEmpty() || was != UserState.ACTIVE) {
      audit.record(
          AuditEvent.builder("recovery.claim", AuditOutcome.OK)
              .userId(userId)
              .target(target)
              .client(client)
              .detail("was", was == UserState.ACTIVE ? null : was.id())
              .build());
    }

    if (installs.moveFirstUser(userId)) {
      audit.record(
          AuditEvent.builder("recovery.first-account", AuditOutcome.OK)
              .userId(userId)
              .target(Long.toString(userId))
              .client(client)
              .detail(AuditService.RECOVERY_RUN, target)
              .build());
    }
  }

  @Override
  public Optional<Long> claimedUserId() {
    RecoveryRun run = running;
    return run == null ? Optional.empty() : claimedUserId(run);
  }

  private Optional<Long> claimedUserId(RecoveryRun run) {
    return runs.find(run.id()).flatMap(RecoveryRun::claimedUserId);
  }

  @Override
  public RecoverySummary summary() {
    RecoveryRun run = running;

    if (run == null) {
      throw notRecovering();
    }

    Optional<AppUser> claimed = claimedUserId(run).flatMap(users::find);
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
        .claimed(claimed.orElse(null), claimed.map(u -> admins.isAdmin(u.id())).orElse(false))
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
      Long keep = clear ? clearingAccount(run) : null;
      List<UserCertificate> cleared = database.inTransaction(() -> recordFinish(run, client, keep));
      running = null;
      token = null;
      ended(cleared);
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

  /** The recovery account, when it may clear the other admins: it holds a current proof. */
  private long clearingAccount(RecoveryRun run) {
    Optional<Long> claimed = claimedUserId(run);

    if (claimed.isEmpty() || !admins.isAdmin(claimed.get())) {
      throw new RefusedException(
          RefusedException.Reason.STATE,
          "clearing the admins needs a recovery account with a current proof of admin on *;"
              + " sign in, prove admin on a cluster, or finish with clearAdmins false");
    }

    return claimed.get();
  }

  /**
   * The finish's transaction: with a recovery account to keep, every other admin certificate
   * deleted and those users' sessions ended; the run marked finished; the audit rows.
   *
   * @return the certificates deleted
   */
  private List<UserCertificate> recordFinish(RecoveryRun run, String client, Long keep) {
    List<UserCertificate> deleted = keep == null ? List.of() : certificates.deleteAdminAll(keep);
    Set<Long> userIds = new TreeSet<>();
    Set<Long> clusterIds = new TreeSet<>();

    for (UserCertificate c : deleted) {
      userIds.add(c.userId());
      clusterIds.add(c.clusterId());
    }

    for (long userId : userIds) {
      users.bumpSessionVersion(userId);
    }

    List<Long> cleared = keep == null ? null : new ArrayList<>(userIds);

    if (!runs.finish(run.id(), clock.instant(), client, cleared)) {
      throw new IllegalStateException("recovery run " + run.id() + " is gone or finished");
    }

    String target = Long.toString(run.id());

    if (keep != null) {
      audit.record(
          AuditEvent.builder("recovery.clear-admins", AuditOutcome.OK)
              .target(target)
              .detail("kept", Long.toString(keep))
              .detail("users", joined(userIds))
              .detail("clusters", joined(clusterIds))
              .build());
    }

    audit.record(
        AuditEvent.builder("recovery.finish", AuditOutcome.OK)
            .target(target)
            .detail("cleared", Boolean.toString(keep != null))
            .build());
    return deleted;
  }

  /** After the commit: the cleared certificates' clients close, the users' sessions end. */
  private void ended(List<UserCertificate> cleared) {
    Set<Long> userIds = new TreeSet<>();

    for (UserCertificate c : cleared) {
      events.publishEvent(new CertificateChangedEvent(c.userId(), c.clusterId()));
      userIds.add(c.userId());
    }

    for (long userId : userIds) {
      events.publishEvent(new UserSessionsEndedEvent(userId, null));
    }
  }

  private static String joined(Set<Long> ids) {
    List<String> out = new ArrayList<>();

    for (long id : ids) {
      out.add(Long.toString(id));
    }

    return String.join(",", out);
  }

  private static RefusedException notRecovering() {
    return new RefusedException(
        RefusedException.Reason.NOT_RECOVERING, "recovery is not running on this instance");
  }
}
