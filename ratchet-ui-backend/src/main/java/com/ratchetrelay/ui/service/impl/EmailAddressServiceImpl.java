package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.mail.MailTexts;
import com.ratchetrelay.ui.mail.Mailer;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.EmailToken;
import com.ratchetrelay.ui.model.user.EmailTokenPurpose;
import com.ratchetrelay.ui.model.user.LocalCredential;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.EmailTokenRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.EmailAddressService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.SignInService;
import com.ratchetrelay.ui.support.FailureLimiter;
import com.ratchetrelay.ui.support.LinkTokens;
import com.ratchetrelay.ui.support.LocalAccountRules;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;

/** The {@link EmailAddressService}. */
public final class EmailAddressServiceImpl implements EmailAddressService {

  private static final Duration LIFETIME = Duration.ofHours(MailTexts.CONFIRM_HOURS);
  private static final String CHANGE = "user.email-change";
  private static final String CONFIRM_SENT = "user.email-confirm-sent";

  /** Confirmation links a user may have sent in a day, the registration's first one included. */
  private static final int LINKS_A_DAY = 5;

  /** How long a local account whose address is not confirmed is kept unused. */
  private static final Duration UNCONFIRMED_KEPT = Duration.ofDays(7);

  private final Database database;
  private final UserRepository users;
  private final EmailTokenRepository tokens;
  private final SignInService signIns;
  private final Mailer mailer;
  private final SetupService setup;
  private final AuditService audit;
  private final Clock clock;
  private final SecureRandom random;
  private final FailureLimiter badTokens;

  /**
   * @param database the database
   * @param users the users
   * @param tokens the links sent
   * @param signIns checks current passwords
   * @param mailer sends the mails
   * @param setup the public URL
   * @param audit the audit log
   * @param clock the clock
   * @param random the source of tokens
   */
  public EmailAddressServiceImpl(
      Database database,
      UserRepository users,
      EmailTokenRepository tokens,
      SignInService signIns,
      Mailer mailer,
      SetupService setup,
      AuditService audit,
      Clock clock,
      SecureRandom random) {
    this.database = database;
    this.users = users;
    this.tokens = tokens;
    this.signIns = signIns;
    this.mailer = mailer;
    this.setup = setup;
    this.audit = audit;
    this.clock = clock;
    this.random = random;
    this.badTokens = new FailureLimiter(clock, 5, Duration.ofMinutes(1));
  }

  @Override
  public String forNewAccount(String email) {
    if (email == null || email.isBlank()) {
      throw new RefusedException(
          RefusedException.Reason.INVALID, "email is needed: the account signs in with it");
    }

    String address = address(email);
    requireFree(address, null);
    return address;
  }

  @Override
  public void sendConfirmation(long userId, String email) {
    if (!mailer.isOn()) {
      return;
    }

    users.localEmail(userId).orElseThrow(() -> noLocalAccount());
    String token = LinkTokens.newToken(random);
    Instant now = clock.instant();
    database.inTransaction(() -> {
      replaceToken(userId, email, token, now);
      return null;
    });
    mailer.queue(MailTexts.confirmEmail(publicUrl(), userId, email, token));
  }

  @Override
  public String change(long userId, String email, String currentPassword, String client) {
    if (!mailer.isOn()) {
      throw new RefusedException(RefusedException.Reason.NOT_AVAILABLE, "mail is off");
    }

    signIns.checkPassword(userId, currentPassword, client, CHANGE);
    String address = address(email);
    AppUser user = users.find(userId).orElseThrow();

    if (user.emailVerified() && user.email().filter(address::equals).isPresent()) {
      throw new RefusedException(
          RefusedException.Reason.INVALID, "this is the account's address already");
    }

    requireFree(address, userId);
    requireLinkAllowed(userId, false);
    sendConfirmation(userId, address);
    return address;
  }

  @Override
  public String resend(long userId) {
    if (!mailer.isOn()) {
      throw new RefusedException(RefusedException.Reason.NOT_AVAILABLE, "mail is off");
    }

    String address = waiting(userId).orElseThrow(() -> nothingToConfirm());
    requireLinkAllowed(userId, true);
    sendConfirmation(userId, address);
    return address;
  }

  /**
   * Refuses a confirmation link past {@link #LINKS_A_DAY} in 24 hours, or, for the same link again,
   * within a minute of the last: so a stranger's address given at registration or in a change
   * cannot be flooded. Counted from the audit log, which every instance shares.
   */
  private void requireLinkAllowed(long userId, boolean again) {
    Instant now = clock.instant();
    AuditQuery query =
        AuditQuery.builder()
            .userId(userId)
            .action(CONFIRM_SENT)
            .from(now.minus(Duration.ofDays(1)))
            .limit(LINKS_A_DAY)
            .build();
    List<AuditEvent> sent = audit.find(query);
    Instant minuteAgo = now.minus(Duration.ofMinutes(1));
    boolean recent =
        again && !sent.isEmpty() && sent.get(0).at().filter(minuteAgo::isBefore).isPresent();

    if (recent) {
      throw new RefusedException(
          RefusedException.Reason.LIMITED, "a link went out less than a minute ago; wait a minute");
    }

    if (sent.size() >= LINKS_A_DAY) {
      throw new RefusedException(
          RefusedException.Reason.LIMITED,
          "five links went out in the last 24 hours; use the latest one, or wait");
    }
  }

  /** The address that waits for its link: a change asked for, else an unconfirmed sign-in one. */
  private Optional<String> waiting(long userId) {
    Optional<String> asked = pending(userId);

    if (asked.isPresent()) {
      return asked;
    }

    AppUser user = users.find(userId).orElseThrow();
    return users
        .localEmail(userId)
        .filter(local -> !user.emailVerified() || user.email().filter(local::equals).isEmpty());
  }

  private static RefusedException nothingToConfirm() {
    return new RefusedException(
        RefusedException.Reason.NOTHING_TO_CONFIRM, "no address of yours waits for its link");
  }

  @Override
  public void confirm(String token, String client) {
    if (!badTokens.allowed(client)) {
      throw new SignInRefusedException(
          SignInRefusedException.Reason.LIMITED, "too many bad links; wait a minute");
    }

    Instant now = clock.instant();
    Optional<EmailToken> found =
        tokens.find(LinkTokens.hash(token), EmailTokenPurpose.CONFIRM, now);
    Optional<AppUser> user =
        found.flatMap(t -> users.find(t.userId())).filter(u -> u.state() != UserState.DISABLED);
    boolean local = user.flatMap(u -> users.localEmail(u.id())).isPresent();

    if (found.isEmpty() || !local) {
      badTokens.failed(client);
      audit.record(
          AuditEvent.builder("user.email-confirm", AuditOutcome.FAILED)
              .userId(found.map(EmailToken::userId).orElse(null))
              .client(client)
              .error("unknown, used or expired link")
              .detail("reason", RefusedException.Reason.TOKEN_INVALID.id())
              .build());
      throw tokenInvalid();
    }

    EmailToken t = found.get();
    AppUser u = user.get();
    Optional<String> old;

    try {
      old = database.inTransaction(() -> confirm(t, u, client));
    } catch (DuplicateKeyException e) {
      throw new RefusedException(
          RefusedException.Reason.EMAIL_TAKEN, "another account holds this address now");
    } catch (RefusedException e) {
      audit.record(
          AuditEvent.builder("user.email-confirm", AuditOutcome.FAILED)
              .userId(u.id())
              .target(Long.toString(u.id()))
              .client(client)
              .error(e.getMessage())
              .detail("reason", e.reason().id())
              .build());
      throw e;
    }

    if (old.isPresent()) {
      mailer.queue(MailTexts.emailChanged(publicUrl(), u.id(), old.get()));
    }
  }

  @Override
  public Optional<String> pending(long userId) {
    return tokens.latest(userId, EmailTokenPurpose.CONFIRM, clock.instant()).map(EmailToken::email);
  }

  private static String address(String email) {
    return LocalAccountRules.mailAddress(email)
        .orElseThrow(() ->
            new RefusedException(
                RefusedException.Reason.INVALID,
                "email is not an address, such as alice@example.com"));
  }

  /**
   * Refuses an address that another local account signs in with, confirmed or not, or that another
   * user holds verified (an unverified holder gives it up at confirmation).
   */
  private void requireFree(String address, Long userId) {
    Optional<LocalCredential> local = users.findCredential(address);

    if (local.isPresent() && (userId == null || local.get().userId() != userId)) {
      throw new RefusedException(
          RefusedException.Reason.EMAIL_TAKEN, "another account holds this address");
    }

    Optional<AppUser> holder = users.findByEmail(address);

    if (holder.isPresent()
        && holder.get().emailVerified()
        && (userId == null || holder.get().id() != userId)) {
      throw new RefusedException(
          RefusedException.Reason.EMAIL_TAKEN, "another account holds this address");
    }
  }

  private String publicUrl() {
    return setup.publicUrl().map(PublicUrl::value).orElseThrow();
  }

  private static RefusedException tokenInvalid() {
    return new RefusedException(
        RefusedException.Reason.TOKEN_INVALID,
        "this link does not work: it was used, replaced or is too old");
  }

  @Override
  public int deleteExpiredLinks(Instant now) {
    return tokens.deleteExpired(now);
  }

  @Override
  public int deleteUnusedUnconfirmed(Instant now) {
    List<Long> deleted = users.deleteUnusedUnconfirmed(now.minus(UNCONFIRMED_KEPT));

    for (long id : deleted) {
      audit.record(
          AuditEvent.builder("user.delete", AuditOutcome.OK)
              .userId(id)
              .target(Long.toString(id))
              .detail("reason", "unconfirmed")
              .build());
    }

    return deleted.size();
  }

  private void replaceToken(long userId, String email, String token, Instant now) {
    tokens.replace(
        userId, EmailTokenPurpose.CONFIRM, LinkTokens.hash(token), email, now, now.plus(LIFETIME));
    audit.record(
        AuditEvent.builder(CONFIRM_SENT, AuditOutcome.OK)
            .userId(userId)
            .target(Long.toString(userId))
            .detail("email-domain", AllowedDomains.domainOf(email).orElse(null))
            .build());
  }

  private Optional<String> confirm(EmailToken t, AppUser u, String client) {
    if (!tokens.delete(t.id())) {
      throw tokenInvalid();
    }

    Optional<AppUser> holder = users.findByEmail(t.email()).filter(h -> h.id() != u.id());
    holder.ifPresent(other -> release(other));
    Optional<String> before = u.email().filter(e -> !e.equals(t.email()));
    users.updateProfile(u.id(), u.displayName(), t.email(), true);
    users.setLocalEmail(u.id(), t.email());
    audit.record(
        AuditEvent.builder("user.email-confirmed", AuditOutcome.OK)
            .userId(u.id())
            .target(Long.toString(u.id()))
            .client(client)
            .detail("email-domain", AllowedDomains.domainOf(t.email()).orElse(null))
            .detail("replaced", Boolean.toString(before.isPresent()))
            .build());
    return before;
  }

  /** Takes the address from another account that has not confirmed it. */
  private void release(AppUser other) {
    if (other.emailVerified()) {
      throw new RefusedException(
          RefusedException.Reason.EMAIL_TAKEN, "another account holds this address now");
    }

    users.updateProfile(other.id(), other.displayName(), null, false);
    audit.record(
        AuditEvent.builder("user.email-released", AuditOutcome.OK)
            .userId(other.id())
            .target(Long.toString(other.id()))
            .detail("reason", "confirmed-elsewhere")
            .build());
  }

  private static RefusedException noLocalAccount() {
    return new RefusedException(
        RefusedException.Reason.NO_LOCAL_ACCOUNT, "only local accounts give an e-mail address");
  }
}
