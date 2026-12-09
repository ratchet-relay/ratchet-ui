package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.auth.ExternalIdentity;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.setup.Install;
import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.LocalCredential;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.RecoveryService;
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
  private final RecoveryService recovery;
  private final AuditService audit;
  private final Clock clock;
  private final FailureLimiter byAddress;
  private final FailureLimiter byClient;
  private final ReentrantLock lock = new ReentrantLock();
  private volatile String dummyHash;

  /**
   * @param database the database
   * @param users the users
   * @param installs the install row (the first account's claim)
   * @param registration open or approval, the allowed domains
   * @param encoder the password encoder
   * @param recovery recovery (the recovery account's claim)
   * @param audit the audit log
   * @param clock the clock
   */
  public SignInServiceImpl(
      Database database,
      UserRepository users,
      InstallRepository installs,
      RegistrationSettingService registration,
      PasswordEncoder encoder,
      RecoveryService recovery,
      AuditService audit,
      Clock clock) {
    this.database = database;
    this.users = users;
    this.installs = installs;
    this.registration = registration;
    this.encoder = encoder;
    this.recovery = recovery;
    this.audit = audit;
    this.clock = clock;
    this.byAddress = new FailureLimiter(clock, FAILURES_PER_MINUTE, Duration.ofMinutes(1));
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
        return locked(() -> database.inTransaction(() -> externalLocked(identity, mode, rules)));
      } catch (DuplicateKeyException e) {
        // Another instance made the same login or e-mail just now: what it made is there to
        // find.
        return locked(() -> database.inTransaction(() -> externalLocked(identity, mode, rules)));
      }
    } catch (SignInRefusedException e) {
      // Refused inside the transaction, which rolled back: the event is recorded after it.
      throw refuse(identity, e.userId().orElse(null), e.reason(), e.getMessage());
    } catch (RefusedException e) {
      throw mode == SignInMode.RECOVERY ? claimRefused(e, identity.method(), null) : e;
    }
  }

  private AppUser externalLocked(ExternalIdentity identity, SignInMode mode, Registration rules) {
    Instant now = clock.instant();
    Optional<AppUser> known = users.findByLogin(identity.provider(), identity.subject());

    if (known.isPresent()) {
      AppUser user = admitted(known.get(), mode);
      users.loginUsed(identity.provider(), identity.subject(), now);
      Profile profile = updateProfile(user, identity);
      AppUser current = claimed(profile.user, mode, null);
      return signedIn(current, identity.method(), now, profile.emailTaken);
    }

    // A confirmed address of a local account counts as verified but never links: local accounts
    // stay apart.
    Optional<AppUser> holder =
        identity.emailVouched()
            ? users
                .findByVerifiedEmail(identity.email().orElseThrow())
                .filter(u -> users.localEmail(u.id()).isEmpty())
            : Optional.empty();

    if (holder.isPresent()) {
      AppUser user = admitted(holder.get(), mode);
      users.addLogin(user.id(), identity.method(), identity.provider(), identity.subject(), now);
      audit.record(
          AuditEvent.builder("user.login-linked", AuditOutcome.OK)
              .userId(user.id())
              .target(Long.toString(user.id()))
              .detail("method", identity.method())
              .detail("by", "verified-email")
              .build());
      Profile profile = updateProfile(user, identity);
      AppUser current = claimed(profile.user, mode, null);
      return signedIn(current, identity.method(), now, profile.emailTaken);
    }

    UserState state = newUserState(mode, rules);
    String name =
        LocalAccountRules.displayName(
            identity.displayName().orElse(null), identity.email().orElse(identity.subject()));
    String email = identity.email().orElse(null);
    boolean taken = email != null && !mayHold(null, email, identity.emailVouched());
    AppUser user = users.create(name, taken ? null : email, identity.emailVouched(), state, now);
    users.addLogin(user.id(), identity.method(), identity.provider(), identity.subject(), now);
    registered(user, identity.method(), mode);
    return signedIn(claimed(user, mode, null), identity.method(), now, taken);
  }

  @Override
  public AppUser registerLocal(String email, String password, String displayName, SignInMode mode) {
    String address =
        LocalAccountRules.mailAddress(email)
            .orElseThrow(() ->
                new RefusedException(
                    RefusedException.Reason.INVALID,
                    "email is not an address, such as alice@example.com"));

    try {
      LocalAccountRules.password(password);
    } catch (IllegalArgumentException e) {
      throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
    }

    String shown = LocalAccountRules.displayName(displayName, address);
    String hash = encoder.encode(password);
    Registration rules = registration.current();

    try {
      return locked(
          () -> database.inTransaction(() -> createLocal(address, shown, hash, mode, rules)));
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
    } catch (RefusedException e) {
      throw mode == SignInMode.RECOVERY ? claimRefused(e, LOCAL, null) : e;
    }
  }

  @Override
  public AppUser local(String email, String password, String client, SignInMode mode) {
    String key = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);

    if (key.length() > 320) {
      key = key.substring(0, 320);
    }

    if (!byAddress.allowed(key) || !byClient.allowed(client)) {
      audit.record(
          AuditEvent.builder(SIGN_IN, AuditOutcome.DENIED)
              .target(LOCAL)
              .client(client)
              .error("too many failed sign-ins; wait a minute")
              .build());
      throw new SignInRefusedException(
          SignInRefusedException.Reason.LIMITED, "too many failed sign-ins; wait a minute");
    }

    Optional<LocalCredential> credential =
        LocalAccountRules.normalizeEmail(email).flatMap(users::findCredential);
    boolean matches =
        password != null
            && LocalAccountRules.fits(password)
            && encoder.matches(
                password, credential.map(LocalCredential::passwordHash).orElseGet(this::dummyHash));

    if (credential.isEmpty() || !matches) {
      byAddress.failed(key);
      byClient.failed(client);
      audit.record(
          AuditEvent.builder(SIGN_IN, AuditOutcome.FAILED)
              .userId(credential.map(LocalCredential::userId).orElse(null))
              .target(LOCAL)
              .client(client)
              .error(credential.isEmpty() ? "unknown address" : "wrong password")
              .build());
      throw new SignInRefusedException(
          SignInRefusedException.Reason.WRONG_CREDENTIALS, "wrong email or password");
    }

    LocalCredential found = credential.get();
    AppUser user = users.find(found.userId()).orElseThrow();

    if (user.state() == UserState.DISABLED && mode != SignInMode.RECOVERY) {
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

    if (mode != SignInMode.RECOVERY) {
      refusedUnlessFirstAccount(user, LOCAL, client);
    }

    try {
      return database.inTransaction(() -> {
        Instant now = clock.instant();

        if (encoder.upgradeEncoding(found.passwordHash())) {
          users.setPasswordHash(user.id(), encoder.encode(password), now);
        }

        return signedIn(claimed(user, mode, client), LOCAL, now, false);
      });
    } catch (RefusedException e) {
      throw mode == SignInMode.RECOVERY ? claimRefused(e, LOCAL, client) : e;
    }
  }

  /**
   * Whether a known user may sign in through an outside method: not disabled, and in setup mode
   * only the first account. In {@link SignInMode#RECOVERY} anyone may (the claim decides).
   */
  private AppUser admitted(AppUser user, SignInMode mode) {
    if (mode == SignInMode.RECOVERY) {
      return user;
    }

    requireNotDisabled(user);
    requireFirstAccount(user);
    return user;
  }

  /**
   * In {@link SignInMode#RECOVERY}, claims the run's recovery account for the user, in the
   * sign-in's transaction (it is made active).
   *
   * @return the user as it is now
   */
  private AppUser claimed(AppUser user, SignInMode mode, String client) {
    if (mode != SignInMode.RECOVERY) {
      return user;
    }

    recovery.claim(user.id(), client);
    return users.find(user.id()).orElseThrow();
  }

  /** A claim refused (the run has another recovery account): audited after the rollback. */
  private RefusedException claimRefused(RefusedException e, String method, String client) {
    audit.record(
        AuditEvent.builder(SIGN_IN, AuditOutcome.DENIED)
            .target(method)
            .client(client)
            .error(e.getMessage())
            .detail("reason", e.reason().id())
            .build());
    return e;
  }

  private UserState newUserState(SignInMode mode, Registration rules) {
    if (mode == SignInMode.RECOVERY) {
      return UserState.ACTIVE;
    }

    if (mode == SignInMode.FIRST_ACCOUNT) {
      Optional<Install> install = installs.find();

      if (install.flatMap(Install::firstUserId).isPresent()) {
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
    String address =
        users
            .localEmail(userId)
            .orElseThrow(() ->
                new RefusedException(
                    RefusedException.Reason.NO_LOCAL_ACCOUNT,
                    "this account has no password: it signs in through a login method"));

    if (!byAddress.allowed(address) || !byClient.allowed(client)) {
      audit.record(
          AuditEvent.builder(action, AuditOutcome.DENIED)
              .userId(userId)
              .target(Long.toString(userId))
              .client(client)
              .error("too many wrong passwords; wait a minute")
              .build());
      throw new SignInRefusedException(
          SignInRefusedException.Reason.LIMITED, "too many wrong passwords; wait a minute");
    }

    LocalCredential credential = users.findCredential(address).orElseThrow();
    boolean matches =
        currentPassword != null
            && LocalAccountRules.fits(currentPassword)
            && encoder.matches(currentPassword, credential.passwordHash());

    if (!matches) {
      byAddress.failed(address);
      byClient.failed(client);
      audit.record(
          AuditEvent.builder(action, AuditOutcome.FAILED)
              .userId(userId)
              .target(Long.toString(userId))
              .client(client)
              .error("wrong current password")
              .build());
      throw new SignInRefusedException(
          SignInRefusedException.Reason.WRONG_CREDENTIALS, "the current password is wrong");
    }

    return credential;
  }

  @Override
  public void changePassword(
      long userId, String currentPassword, String newPassword, String client) {
    LocalCredential credential = verifyCurrent(userId, currentPassword, client, PASSWORD_CHANGE);

    try {
      LocalAccountRules.password(newPassword);
    } catch (IllegalArgumentException e) {
      throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
    }

    if (encoder.matches(newPassword, credential.passwordHash())) {
      throw new RefusedException(
          RefusedException.Reason.INVALID, "the new password is the current one");
    }

    String hash = encoder.encode(newPassword);
    AuditEvent changed =
        AuditEvent.builder(PASSWORD_CHANGE, AuditOutcome.OK)
            .userId(userId)
            .target(Long.toString(userId))
            .client(client)
            .detail("was-set-by-admin", credential.mustChange() ? "true" : null)
            .build();
    database.inTransaction(() -> {
      users.setPassword(userId, hash, false, clock.instant());
      users.bumpSessionVersion(userId);
      audit.record(changed);
      return null;
    });
  }

  @Override
  public AppUser passkey(long userId, long passkeyId, String client, SignInMode mode) {
    AppUser user = users.find(userId).orElseThrow(() -> passkeyNotAccepted());

    if (user.state() == UserState.DISABLED && mode != SignInMode.RECOVERY) {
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

    if (mode != SignInMode.RECOVERY) {
      refusedUnlessFirstAccount(user, "passkey", client);
    }

    try {
      return database.inTransaction(() -> passkeySignedIn(user, passkeyId, client, mode));
    } catch (RefusedException e) {
      throw mode == SignInMode.RECOVERY ? claimRefused(e, "passkey", client) : e;
    }
  }

  /** A passkey sign-in's transaction: the claim in recovery, the sign-in and its audit row. */
  private AppUser passkeySignedIn(AppUser user, long passkeyId, String client, SignInMode mode) {
    AppUser current = claimed(user, mode, client);
    users.signedIn(current.id(), clock.instant());
    audit.record(
        AuditEvent.builder(SIGN_IN, AuditOutcome.OK)
            .userId(current.id())
            .target("passkey")
            .client(client)
            .detail("passkey", Long.toString(passkeyId))
            .detail("state", current.state() == UserState.ACTIVE ? null : current.state().id())
            .build());
    return users.find(current.id()).orElseThrow();
  }

  /** Creates a local account and signs it in: in the registration's transaction. */
  private AppUser createLocal(
      String email, String shown, String hash, SignInMode mode, Registration rules) {
    if (users.findCredential(email).isPresent()
        || users.findByEmail(email).filter(AppUser::emailVerified).isPresent()) {
      throw taken();
    }

    UserState state = newUserState(mode, rules);
    Instant now = clock.instant();
    AppUser user = users.create(shown, null, false, state, now);
    users.addCredential(user.id(), email, hash, now);
    registered(user, LOCAL, mode);
    return signedIn(claimed(user, mode, null), LOCAL, now, false);
  }

  private static SignInRefusedException passkeyNotAccepted() {
    return new SignInRefusedException(
        SignInRefusedException.Reason.WRONG_CREDENTIALS, "the passkey was not accepted");
  }

  private AppUser signedIn(AppUser user, String method, Instant now, boolean emailTaken) {
    users.signedIn(user.id(), now);
    audit.record(
        AuditEvent.builder(SIGN_IN, AuditOutcome.OK)
            .userId(user.id())
            .target(method)
            .detail("state", user.state() == UserState.ACTIVE ? null : user.state().id())
            .detail("email-taken", emailTaken ? "true" : null)
            .build());
    return users.find(user.id()).orElseThrow();
  }

  /**
   * Display name and e-mail from the provider. An address the provider vouches for replaces the
   * stored one unless another user holds it verified (it takes the address from an unverified
   * holder); any other one (verified by the method's switch alone, or not at all) replaces only an
   * unverified one, and only when nobody else holds it (a verified address is not lost to a method
   * that does not vouch for it).
   */
  private Profile updateProfile(AppUser user, ExternalIdentity identity) {
    String name =
        LocalAccountRules.displayName(identity.displayName().orElse(null), user.displayName());
    String email = user.email().orElse(null);
    boolean verified = user.emailVerified();
    boolean taken = false;
    Optional<String> given = identity.email();

    if (given.isPresent() && identity.emailVouched()) {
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
   * Whether a user may hold an address (one user per address). A local account's address is held by
   * it alone, confirmed or not. Otherwise a verified claim takes the address from an unverified
   * holder, audited as {@code user.email-released} on that holder.
   *
   * @param userId the user, or null for one about to be made
   * @param email the address, stored form
   * @param verified whether the claim is verified
   * @return true when the user may store it
   */
  private boolean mayHold(Long userId, String email, boolean verified) {
    // A local account holds its address from registration on, confirmed or not.
    Optional<LocalCredential> local = users.findCredential(email);

    if (local.isPresent() && (userId == null || local.get().userId() != userId)) {
      return false;
    }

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

  private static AppUser requireNotDisabled(AppUser user) {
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
            .detail("email-domain", identity.email().flatMap(AllowedDomains::domainOf).orElse(null))
            .detail(
                "email-verified",
                identity.email().isPresent() ? Boolean.toString(identity.emailVerified()) : null)
            .detail(
                "email-verified-by",
                identity.emailVerified() ? (identity.emailVouched() ? "provider" : "switch") : null)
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

  /**
   * In setup mode only the first account signs in, once it is claimed: anyone else is refused (in a
   * transaction, which then rolls back). Once setup mode ends, everyone signs in, the first cluster
   * added or not.
   */
  private void requireFirstAccount(AppUser user) {
    Optional<Install> install = installs.find();

    if (install.isPresent()
        && install.get().state() == InstallState.SETUP
        && install.get().firstUserId().map(id -> id != user.id()).orElse(false)) {
      SignInRefusedException e = firstAccountExists();
      throw new SignInRefusedException(e.reason(), e.getMessage(), user.id());
    }
  }

  /** {@link #requireFirstAccount}, audited, for a sign-in outside a transaction. */
  private void refusedUnlessFirstAccount(AppUser user, String method, String client) {
    try {
      requireFirstAccount(user);
    } catch (SignInRefusedException e) {
      audit.record(
          AuditEvent.builder(SIGN_IN, AuditOutcome.DENIED)
              .userId(user.id())
              .target(method)
              .client(client)
              .error(e.getMessage())
              .detail("reason", e.reason().id())
              .build());
      throw e;
    }
  }

  private static RefusedException taken() {
    return new RefusedException(
        RefusedException.Reason.EMAIL_TAKEN, "another account holds this address");
  }
}
