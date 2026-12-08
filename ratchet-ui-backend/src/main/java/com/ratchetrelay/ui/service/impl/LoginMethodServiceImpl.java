package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.LoginPresets;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.exception.OidcDiscoveryException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodChange;
import com.ratchetrelay.ui.model.auth.LoginMethodCheck;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.repository.LoginMethodRepository;
import com.ratchetrelay.ui.security.OidcDiscovery;
import com.ratchetrelay.ui.security.impl.OidcDiscoveryImpl;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.MailSettingService;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.StringJoiner;

/**
 * The {@link LoginMethodService}: presets in memory, the rest in the {@link LoginMethodRepository}.
 */
public final class LoginMethodServiceImpl implements LoginMethodService {

  private static final int MAX_NAME = 100;
  private static final int MAX_CLIENT_ID = 255;

  private final LoginPresets presets;
  private final Database database;
  private final LoginMethodRepository methods;
  private final Keyring keyring;
  private final OidcDiscovery discovery;
  private final AuditService audit;
  private final Clock clock;
  private final MailSettingService mail;

  /**
   * @param presets the methods set by properties
   * @param database the database
   * @param methods the stored methods
   * @param keyring seals the client secrets
   * @param discovery reads OIDC discovery documents
   * @param audit the audit log
   * @param clock the clock
   * @param mail the mail settings (local accounts need mail on)
   */
  public LoginMethodServiceImpl(
      LoginPresets presets,
      Database database,
      LoginMethodRepository methods,
      Keyring keyring,
      OidcDiscovery discovery,
      AuditService audit,
      Clock clock,
      MailSettingService mail) {
    this.presets = presets;
    this.database = database;
    this.methods = methods;
    this.keyring = keyring;
    this.discovery = discovery;
    this.audit = audit;
    this.clock = clock;
    this.mail = mail;
  }

  @Override
  public List<LoginMethod> list() {
    List<LoginMethod> out = new ArrayList<>(presets.methods().values());

    for (LoginMethod m : methods.list()) {
      if (!presets.methods().containsKey(m.slug())) {
        out.add(m);
      }
    }

    return out;
  }

  @Override
  public Optional<LoginMethod> find(String slug) {
    LoginMethod preset = presets.methods().get(slug);

    if (preset != null) {
      return Optional.of(preset);
    }

    return stored(slug);
  }

  @Override
  public LoginMethod create(LoginMethodChange change) {
    LoginMethodKind kind =
        change.kind().orElseThrow(() -> invalid("kind is needed: oidc, github, local or passkey"));
    String slug = slugFor(kind, change);

    if (find(slug).isPresent()) {
      throw new RefusedException(
          RefusedException.Reason.EXISTS, "a login method \"" + slug + "\" exists");
    }

    if (kind != LoginMethodKind.OIDC && list().stream().anyMatch(m -> m.kind() == kind)) {
      throw new RefusedException(
          RefusedException.Reason.EXISTS,
          "there is a " + kind.id() + " login method already; there can be one");
    }

    String name = name(change.displayName().orElse(null), kind, slug);
    String clientId = null;
    String secret = null;
    String issuer = null;

    if (kind == LoginMethodKind.LOCAL || kind == LoginMethodKind.PASSKEY) {
      if (change.clientId().isPresent()
          || change.clientSecret().isPresent()
          || change.issuer().isPresent()) {
        throw invalid(kind.id() + " takes no client id, client secret or issuer");
      }
    } else {
      clientId = clientId(change.clientId().orElse(null));
      secret = required(change.clientSecret().orElse(null), "the client secret");

      if (kind == LoginMethodKind.OIDC) {
        issuer = issuer(change.issuer().orElse(null));
      } else if (change.issuer().isPresent()) {
        throw invalid("GitHub takes no issuer");
      }
    }

    boolean verifies = kind == LoginMethodKind.OIDC && change.verifiesEmail().orElse(false);
    boolean enabled = change.enabled().orElse(true);

    if (kind == LoginMethodKind.LOCAL && enabled) {
      requireMailNotOff();
    }

    long now = clock.millis();
    String sealed = secret == null ? null : seal(slug, secret);
    LoginMethod method =
        LoginMethod.builder(slug, kind, name)
            .clientId(clientId)
            .issuer(issuer)
            .verifiesEmail(verifies)
            .enabled(enabled)
            .build();
    AuditEvent event =
        AuditEvent.builder("login-method.create", AuditOutcome.OK)
            .target(slug)
            .detail("kind", kind.id())
            .detail("issuer", issuer)
            .detail("client-id", clientId)
            .detail("verifies-email", verifies ? "true" : null)
            .detail("enabled", Boolean.toString(enabled))
            .build();
    database.inTransaction(() -> {
      methods.insert(method, sealed, Instant.ofEpochMilli(now));
      audit.record(event);
      return null;
    });
    return stored(slug).orElseThrow();
  }

  @Override
  public LoginMethod update(String slug, LoginMethodChange change) {
    LoginMethod current = storedOrRefuse(slug);

    if (change.slug().isPresent() && !change.slug().get().equals(slug)) {
      throw invalid("the slug cannot change: it is in the redirect URI registered at the provider");
    }

    if (change.kind().isPresent() && change.kind().get() != current.kind()) {
      throw invalid("the kind cannot change");
    }

    LoginMethodKind kind = current.kind();
    StringJoiner changed = new StringJoiner(",");
    String name = current.displayName();

    if (change.displayName().isPresent() && !change.displayName().get().strip().equals(name)) {
      name = name(change.displayName().get(), kind, slug);
      changed.add("name");
    }

    String clientId = current.clientId().orElse(null);
    String issuer = current.issuer().orElse(null);
    String sealed = null;

    if (kind == LoginMethodKind.LOCAL || kind == LoginMethodKind.PASSKEY) {
      if (change.clientId().isPresent()
          || change.clientSecret().isPresent()
          || change.issuer().isPresent()) {
        throw invalid(kind.id() + " takes no client id, client secret or issuer");
      }
    } else {
      if (change.clientId().isPresent() && !change.clientId().get().strip().equals(clientId)) {
        clientId = clientId(change.clientId().get());
        changed.add("client-id");
      }

      if (change.clientSecret().isPresent()) {
        sealed = seal(slug, required(change.clientSecret().get(), "the client secret"));
        changed.add("client-secret");
      }

      if (kind == LoginMethodKind.OIDC) {
        if (change.issuer().isPresent() && !change.issuer().get().strip().equals(issuer)) {
          issuer = issuer(change.issuer().get());
          changed.add("issuer");
        }
      } else if (change.issuer().isPresent()) {
        throw invalid("GitHub takes no issuer");
      }
    }

    boolean verifies = current.verifiesEmail();

    if (kind == LoginMethodKind.OIDC
        && change.verifiesEmail().isPresent()
        && change.verifiesEmail().get() != verifies) {
      verifies = change.verifiesEmail().get();
      changed.add("verifies-email");
    }

    boolean enabled = current.enabled();

    if (change.enabled().isPresent() && change.enabled().get() != enabled) {
      enabled = change.enabled().get();

      if (kind == LoginMethodKind.LOCAL && enabled) {
        requireMailNotOff();
      }

      changed.add("enabled");
    }

    if (changed.length() == 0) {
      return current;
    }

    LoginMethod method =
        LoginMethod.builder(slug, kind, name)
            .clientId(clientId)
            .issuer(issuer)
            .verifiesEmail(verifies)
            .enabled(enabled)
            .build();
    AuditEvent event =
        AuditEvent.builder("login-method.update", AuditOutcome.OK)
            .target(slug)
            .detail("changed", changed.toString())
            .detail("enabled", Boolean.toString(enabled))
            .build();
    String newSecret = sealed;
    database.inTransaction(() -> {
      methods.update(method, newSecret, clock.instant());
      audit.record(event);
      return null;
    });
    return stored(slug).orElseThrow();
  }

  @Override
  public void delete(String slug) {
    storedOrRefuse(slug);
    database.inTransaction(() -> {
      methods.delete(slug);
      audit.record(AuditEvent.builder("login-method.delete", AuditOutcome.OK).target(slug).build());
      return null;
    });
  }

  @Override
  public LoginMethodCheck test(String slug) {
    LoginMethod method = find(slug).orElseThrow(() -> notFound(slug));

    if (method.kind() != LoginMethodKind.OIDC) {
      return LoginMethodCheck.ok(null);
    }

    try {
      return LoginMethodCheck.ok(discovery.discover(method.issuer().orElseThrow()));
    } catch (OidcDiscoveryException e) {
      return LoginMethodCheck.failed(e.getMessage());
    }
  }

  @Override
  public Optional<String> clientSecret(String slug) {
    if (presets.methods().containsKey(slug)) {
      return presets.secret(slug);
    }

    Optional<String> sealed = methods.sealedSecret(slug);
    return sealed.map(v ->
        new String(
            keyring.open(Base64.getDecoder().decode(v), context(slug)), StandardCharsets.UTF_8));
  }

  @Override
  public boolean localAccountsOn() {
    return find(LoginMethod.LOCAL_SLUG).map(LoginMethod::enabled).orElse(false);
  }

  /**
   * Local accounts need mail: refuses turning them on while mail is off. Mail not yet answered (the
   * wizard's Email step comes after Authentication) does not refuse.
   */
  private void requireMailNotOff() {
    if (mail.enabled().equals(Optional.of(false))) {
      throw new RefusedException(
          RefusedException.Reason.MAIL_REQUIRED,
          "local accounts need mail (password resets, address confirmation): turn mail on first");
    }
  }

  private Optional<LoginMethod> stored(String slug) {
    if (presets.methods().containsKey(slug)) {
      return Optional.empty();
    }

    return methods.find(slug);
  }

  private LoginMethod storedOrRefuse(String slug) {
    if (presets.methods().containsKey(slug)) {
      throw new RefusedException(
          RefusedException.Reason.PRESET,
          "the login method \""
              + slug
              + "\" is set by "
              + LoginPresets.PREFIX
              + ".*; change it there");
    }

    return stored(slug).orElseThrow(() -> notFound(slug));
  }

  /** The slug of a method created without one: github's for GitHub, else one from its name. */
  private static String slugFromName(LoginMethodKind kind, LoginMethodChange change) {
    if (kind == LoginMethodKind.GITHUB) {
      return LoginMethod.GITHUB_SLUG;
    }

    Optional<String> fromName = LoginMethod.slugFrom(change.displayName().orElse(null));
    return fromName.orElseThrow(() -> invalid("a slug or a name is needed"));
  }

  private String slugFor(LoginMethodKind kind, LoginMethodChange change) {
    if (kind == LoginMethodKind.PASSKEY) {
      if (change.slug().isPresent() && !change.slug().get().equals(LoginMethod.PASSKEY_SLUG)) {
        throw invalid("the passkey method has the slug \"passkey\"");
      }

      return LoginMethod.PASSKEY_SLUG;
    }

    if (kind == LoginMethodKind.LOCAL) {
      if (change.slug().isPresent() && !change.slug().get().equals(LoginMethod.LOCAL_SLUG)) {
        throw invalid("the local accounts method has the slug \"local\"");
      }

      return LoginMethod.LOCAL_SLUG;
    }

    String slug = change.slug().orElseGet(() -> slugFromName(kind, change));

    try {
      LoginMethod.checkSlug(slug);
    } catch (IllegalArgumentException e) {
      throw invalid(e.getMessage());
    }

    if (slug.equals(LoginMethod.LOCAL_SLUG)) {
      throw invalid("the slug \"local\" is for local accounts");
    }

    if (slug.equals(LoginMethod.PASSKEY_SLUG)) {
      throw invalid("the slug \"passkey\" is for passkey sign-in");
    }

    return slug;
  }

  private String issuer(String issuer) {
    String checked;

    try {
      checked = OidcDiscoveryImpl.checkIssuer(issuer);
    } catch (IllegalArgumentException e) {
      throw invalid(e.getMessage());
    }

    try {
      discovery.discover(checked);
    } catch (OidcDiscoveryException e) {
      throw invalid("the issuer's discovery document: " + e.getMessage());
    }

    return checked;
  }

  private String seal(String slug, String secret) {
    return Base64.getEncoder()
        .encodeToString(keyring.seal(secret.getBytes(StandardCharsets.UTF_8), context(slug)));
  }

  private static String context(String slug) {
    return "auth_provider.client_secret:" + slug;
  }

  private static String name(String given, LoginMethodKind kind, String slug) {
    String name =
        given == null || given.isBlank()
            ? switch (kind) {
              case LOCAL -> "User name and password";
              case GITHUB -> "GitHub";
              case PASSKEY -> "Passkey";
              case OIDC -> slug;
            }
            : given.strip();

    if (name.length() > MAX_NAME) {
      throw invalid("the name is longer than " + MAX_NAME + " characters");
    }

    return name;
  }

  private static String clientId(String value) {
    String id = required(value, "the client id");

    if (id.length() > MAX_CLIENT_ID) {
      throw invalid("the client id is longer than " + MAX_CLIENT_ID + " characters");
    }

    return id;
  }

  private static String required(String value, String what) {
    if (value == null || value.isBlank()) {
      throw invalid(what + " is needed");
    }

    return value.strip();
  }

  private static RefusedException invalid(String message) {
    return new RefusedException(RefusedException.Reason.INVALID, message);
  }

  private static RefusedException notFound(String slug) {
    return new RefusedException(
        RefusedException.Reason.NOT_FOUND, "no login method \"" + slug + "\"");
  }
}
