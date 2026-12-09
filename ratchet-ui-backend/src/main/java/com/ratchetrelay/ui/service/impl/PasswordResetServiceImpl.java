package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.event.UserSessionsEndedEvent;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.mail.MailTexts;
import com.ratchetrelay.ui.mail.Mailer;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.unlock.Passkey;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.EmailToken;
import com.ratchetrelay.ui.model.user.EmailTokenPurpose;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.EmailTokenRepository;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.PasswordResetService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.support.FailureLimiter;
import com.ratchetrelay.ui.support.LinkTokens;
import com.ratchetrelay.ui.support.LocalAccountRules;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

/** The {@link PasswordResetService}. */
public final class PasswordResetServiceImpl implements PasswordResetService {

  private static final Duration LIFETIME = Duration.ofMinutes(MailTexts.RESET_MINUTES);
  private static final String REQUESTED = "user.password-reset-requested";
  private static final String RESET = "user.password-reset";

  private final ApplicationEventPublisher events;
  private final Database database;
  private final UserRepository users;
  private final UnlockMethodRepository unlocks;
  private final UserCertRepository certs;
  private final EmailTokenRepository tokens;
  private final PasswordEncoder encoder;
  private final Mailer mailer;
  private final SetupService setup;
  private final AuditService audit;
  private final Clock clock;
  private final SecureRandom random;
  private final FailureLimiter byClient;
  private final FailureLimiter byAddress;
  private final FailureLimiter badTokens;

  /**
   * @param database the database
   * @param users the users
   * @param unlocks passkeys and passphrases (deleted when an account is taken over)
   * @param certs cluster certificates (deleted when an account is taken over)
   * @param tokens the links sent
   * @param encoder the password encoder
   * @param mailer sends the mails
   * @param setup the public URL
   * @param audit the audit log
   * @param clock the clock
   * @param random the source of tokens
   * @param events where {@link UserSessionsEndedEvent} goes
   */
  public PasswordResetServiceImpl(
      Database database,
      UserRepository users,
      UnlockMethodRepository unlocks,
      UserCertRepository certs,
      EmailTokenRepository tokens,
      PasswordEncoder encoder,
      Mailer mailer,
      SetupService setup,
      AuditService audit,
      Clock clock,
      SecureRandom random,
      ApplicationEventPublisher events) {
    this.events = events;
    this.database = database;
    this.users = users;
    this.unlocks = unlocks;
    this.certs = certs;
    this.tokens = tokens;
    this.encoder = encoder;
    this.mailer = mailer;
    this.setup = setup;
    this.audit = audit;
    this.clock = clock;
    this.random = random;
    this.byClient = new FailureLimiter(clock, 5, Duration.ofMinutes(1));
    this.byAddress = new FailureLimiter(clock, 3, Duration.ofHours(1));
    this.badTokens = new FailureLimiter(clock, 5, Duration.ofMinutes(1));
  }

  @Override
  public void request(String email, String client) {
    if (!mailer.isOn()) {
      throw new RefusedException(
          RefusedException.Reason.NOT_AVAILABLE, "mail is off: ask an admin for a new password");
    }

    if (!byClient.allowed(client)) {
      audit.record(
          AuditEvent.builder(REQUESTED, AuditOutcome.DENIED)
              .client(client)
              .error("too many requests; wait a minute")
              .detail("reason", "limited")
              .build());
      throw new SignInRefusedException(
          SignInRefusedException.Reason.LIMITED, "too many requests; wait a minute");
    }

    byClient.failed(client);
    String address =
        LocalAccountRules.mailAddress(email)
            .orElseThrow(() ->
                new RefusedException(
                    RefusedException.Reason.INVALID,
                    "email is not an address, such as alice@example.com"));
    String domain = AllowedDomains.domainOf(address).orElse(null);

    if (!byAddress.allowed(address)) {
      denied(client, "limited", domain, null);
      return;
    }

    byAddress.failed(address);
    Optional<AppUser> user =
        users
            .findCredential(address)
            .flatMap(c -> users.find(c.userId()))
            .filter(u -> resetsTo(u, address));

    if (user.isEmpty()) {
      denied(client, "no-account", domain, null);
      return;
    }

    if (!mayReset(user.get())) {
      denied(client, "state", domain, user.get().id());
      return;
    }

    long id = user.get().id();
    String token = LinkTokens.newToken(random);
    Instant now = clock.instant();
    AuditEvent requested =
        AuditEvent.builder(REQUESTED, AuditOutcome.OK)
            .userId(id)
            .target(Long.toString(id))
            .client(client)
            .build();
    database.inTransaction(() -> {
      tokens.replace(
          id, EmailTokenPurpose.RESET, LinkTokens.hash(token), address, now, now.plus(LIFETIME));
      audit.record(requested);
      return null;
    });
    mailer.queue(MailTexts.passwordReset(publicUrl(), id, address, token));
  }

  @Override
  public void confirm(String token, String newPassword, String client) {
    if (!badTokens.allowed(client)) {
      throw new SignInRefusedException(
          SignInRefusedException.Reason.LIMITED, "too many bad links; wait a minute");
    }

    Optional<EmailToken> found =
        tokens.find(LinkTokens.hash(token), EmailTokenPurpose.RESET, clock.instant());
    Optional<AppUser> user =
        found
            .flatMap(t -> users.find(t.userId()))
            .filter(u -> mayReset(u) && resetsTo(u, found.get().email()));

    if (found.isEmpty() || user.isEmpty()) {
      badTokens.failed(client);
      audit.record(
          AuditEvent.builder(RESET, AuditOutcome.FAILED)
              .userId(found.map(EmailToken::userId).orElse(null))
              .client(client)
              .error("unknown, used or expired link")
              .detail("reason", RefusedException.Reason.TOKEN_INVALID.id())
              .build());
      throw tokenInvalid();
    }

    AppUser u = user.get();
    long id = u.id();
    boolean takeOver = !u.emailVerified();

    try {
      LocalAccountRules.password(newPassword);
    } catch (IllegalArgumentException e) {
      throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
    }

    String hash = encoder.encode(newPassword);
    EmailToken t = found.get();
    AuditEvent reset =
        AuditEvent.builder(RESET, AuditOutcome.OK)
            .userId(id)
            .target(Long.toString(id))
            .client(client)
            .detail("took-over", takeOver ? "true" : null)
            .build();
    database.inTransaction(() -> reset(t, u, takeOver, hash, reset));
    events.publishEvent(new UserSessionsEndedEvent(id, null));
    mailer.queue(MailTexts.passwordWasReset(publicUrl(), id, t.email()));
  }

  /** Uses the link and sets the password: the body of the reset's transaction. */
  private Void reset(EmailToken t, AppUser u, boolean takeOver, String hash, AuditEvent reset) {
    if (!tokens.delete(t.id())) {
      throw tokenInvalid();
    }

    if (takeOver) {
      takeOver(u, t.email());
    }

    users.setPassword(u.id(), hash, false, clock.instant());
    users.bumpSessionVersion(u.id());
    audit.record(reset);
    return null;
  }

  /**
   * Whether a reset for an address goes to this user: its confirmed address, or the address its
   * local account signs in with while none is confirmed (a takeover).
   */
  private boolean resetsTo(AppUser user, String address) {
    if (user.emailVerified()) {
      return user.email().filter(address::equals).isPresent();
    }

    return users.localEmail(user.id()).filter(address::equals).isPresent();
  }

  /**
   * Whether a user may reset: active; or, for a takeover, pending too (whoever registered with the
   * address may have done so while registration needs approval).
   */
  private static boolean mayReset(AppUser user) {
    return user.state() == UserState.ACTIVE
        || (!user.emailVerified() && user.state() == UserState.PENDING);
  }

  /**
   * Takes an unconfirmed account over for the address's owner, in the reset's transaction: confirms
   * the address (another user holding it unverified gives it up), shows the address as the name,
   * and deletes the passkeys, the passphrase and the cluster certificates.
   */
  private void takeOver(AppUser user, String address) {
    Optional<AppUser> holder = users.findByEmail(address).filter(h -> h.id() != user.id());

    if (holder.isPresent()) {
      AppUser other = holder.get();
      users.updateProfile(other.id(), other.displayName(), null, false);
    }

    users.updateProfile(user.id(), address, address, true);

    for (Passkey passkey : unlocks.passkeys(user.id())) {
      unlocks.deletePasskey(passkey.id(), user.id());
    }

    unlocks.deletePassphrase(user.id());

    for (UserCertificate cert : certs.forUser(user.id())) {
      certs.delete(user.id(), cert.clusterId());
    }

    tokens.deleteAll(user.id(), EmailTokenPurpose.CONFIRM);
  }

  private void denied(String client, String reason, String domain, Long userId) {
    audit.record(
        AuditEvent.builder(REQUESTED, AuditOutcome.DENIED)
            .userId(userId)
            .target(userId == null ? null : Long.toString(userId))
            .client(client)
            .detail("reason", reason)
            .detail("email-domain", domain)
            .build());
  }

  private String publicUrl() {
    return setup.publicUrl().map(PublicUrl::value).orElseThrow();
  }

  private static RefusedException tokenInvalid() {
    return new RefusedException(
        RefusedException.Reason.TOKEN_INVALID,
        "this link does not work: it was used, replaced or is too old");
  }
}
