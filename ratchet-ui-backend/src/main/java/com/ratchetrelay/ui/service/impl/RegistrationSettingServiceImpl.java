package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.LoginPresets;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.event.DatabaseOpenedEvent;
import com.ratchetrelay.ui.exception.ConfigFileException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.setting.SettingValue;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.MailSettingService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.support.SettingAudits;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.context.ApplicationListener;

/**
 * The {@link RegistrationSettingService}: the properties read at start (a bad one stops it), the
 * stored values in the {@code setting} table, read at each use. When the database opens, the
 * verification in force (stored, else the property) with mail off (a preset, else stored) fails the
 * open: no address could be confirmed; so do local accounts on with mail off (R7): no password
 * could be reset.
 */
public final class RegistrationSettingServiceImpl
    implements RegistrationSettingService, ApplicationListener<DatabaseOpenedEvent> {

  /** The mode property. */
  public static final String MODE_PROPERTY = RatchetUiConfiguration.PREFIX + ".registration.mode";

  /** The domains property. */
  public static final String DOMAINS_PROPERTY = RatchetUiConfiguration.PREFIX + ".allowed-domains";

  /** The verification property. */
  public static final String VERIFICATION_PROPERTY =
      RatchetUiConfiguration.PREFIX + ".registration.local-email-verification";

  private static final String ACTION = "settings.registration";
  private static final String VERIFICATION_ACTION = "settings.local-email-verification";
  private static final String TARGET = "registration";

  private final RegistrationMode propertyMode;
  private final AllowedDomains propertyDomains;
  private final Boolean propertyVerification;
  private final Database database;
  private final SettingRepository settings;
  private final AuditService audit;
  private final LoginMethodService loginMethods;
  private final MailSettingService mail;

  /**
   * @param ui the properties (the defaults admins override)
   * @param database the database
   * @param settings the setting table
   * @param audit the audit log
   * @param loginMethods the login methods (whether local accounts are on)
   * @param mail the mail settings (the verification needs mail on)
   * @throws IllegalStateException when a property is not valid
   */
  public RegistrationSettingServiceImpl(
      RatchetUiConfiguration ui,
      Database database,
      SettingRepository settings,
      AuditService audit,
      LoginMethodService loginMethods,
      MailSettingService mail) {
    this.database = database;
    this.settings = settings;
    this.audit = audit;
    this.loginMethods = loginMethods;
    this.mail = mail;
    String verification = ui.registration().localEmailVerification();
    this.propertyVerification =
        verification == null || verification.isBlank()
            ? null
            : parseVerification(verification.strip());

    try {
      String mode = ui.registration().mode();
      this.propertyMode =
          mode == null || mode.isBlank() ? null : RegistrationMode.fromId(mode.strip());
      List<String> domains = ui.allowedDomains();
      this.propertyDomains = domains != null ? AllowedDomains.of(domains) : null;
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException(
          "Cannot start: " + MODE_PROPERTY + " or " + DOMAINS_PROPERTY + ": " + e.getMessage(), e);
    }
  }

  /**
   * Runs when the database opens, at start before the web server opens: a failure stops the start,
   * the reason in the log (settings that cannot work together, fixed by the operator).
   */
  @Override
  public void onApplicationEvent(DatabaseOpenedEvent event) {
    SettingValue<Boolean> verification = verificationSetting();

    if (verification.value().orElse(false) && mail.enabled().equals(Optional.of(false))) {
      throw new ConfigFileException(
          "local accounts must confirm their e-mail address ("
              + LOCAL_EMAIL_VERIFICATION
              + " is true, from "
              + (verification.isStored() ? "the database" : VERIFICATION_PROPERTY)
              + "), but mail is off (from "
              + (mail.isPreset() ? MailSettingServiceImpl.PREFIX + ".enabled" : "the database")
              + "): turn mail on, or the setting off");
    }

    if (loginMethods.localAccountsOn() && mail.enabled().equals(Optional.of(false))) {
      throw new ConfigFileException(localAccountsWithoutMail());
    }
  }

  /** Local accounts on with mail off: the start check's reason, naming where each comes from. */
  private String localAccountsWithoutMail() {
    boolean preset =
        loginMethods.find(LoginMethod.LOCAL_SLUG).map(LoginMethod::preset).orElse(false);
    return "local accounts are on (from "
        + (preset ? LoginPresets.PREFIX + ".local" : "the database")
        + "), but mail is off (from "
        + (mail.isPreset() ? MailSettingServiceImpl.PREFIX + ".enabled" : "the database")
        + "): local accounts need mail; turn mail on, or local accounts off";
  }

  @Override
  public Registration current() {
    return new Registration(modeSetting(), domainsSetting(), verificationSetting());
  }

  @Override
  public Registration setLocalEmailVerification(boolean on) {
    return database.inTransaction(() -> storeVerification(on));
  }

  @Override
  public Registration resetLocalEmailVerification() {
    return database.inTransaction(() -> removeVerification());
  }

  @Override
  public boolean localEmailVerificationRequired() {
    return verificationSetting().value().orElse(false)
        && loginMethods.find(LoginMethod.LOCAL_SLUG).map(LoginMethod::enabled).orElse(false);
  }

  @Override
  public boolean localEmailVerificationFallback() {
    return verificationSetting().fallback().orElse(false);
  }

  @Override
  public Registration set(RegistrationMode mode, AllowedDomains domains) {
    return database.inTransaction(() -> store(mode, domains));
  }

  @Override
  public Registration resetMode() {
    return database.inTransaction(() -> removeMode());
  }

  @Override
  public Registration resetDomains() {
    return database.inTransaction(() -> removeDomains());
  }

  private SettingValue<RegistrationMode> modeSetting() {
    RegistrationMode stored = settings.get(MODE).map(RegistrationMode::fromId).orElse(null);
    return SettingValue.of(stored, propertyMode, null);
  }

  private SettingValue<AllowedDomains> domainsSetting() {
    AllowedDomains stored = settings.get(DOMAINS).map(AllowedDomains::parse).orElse(null);
    return SettingValue.of(stored, propertyDomains, AllowedDomains.any());
  }

  private SettingValue<Boolean> verificationSetting() {
    Boolean stored = settings.get(LOCAL_EMAIL_VERIFICATION).map(Boolean::valueOf).orElse(null);
    return SettingValue.of(stored, propertyVerification, Boolean.FALSE);
  }

  /**
   * Refuses while mail is off. Not decided yet is allowed: in the wizard the authentication step
   * comes before SMTP, which then cannot turn mail off while the setting is on.
   */
  private void requireMail() {
    if (mail.enabled().equals(Optional.of(false))) {
      throw new RefusedException(
          RefusedException.Reason.NOT_AVAILABLE,
          "mail is off: confirming addresses needs mail; turn it on first (SMTP)");
    }
  }

  private static Boolean parseVerification(String value) {
    return switch (value.toLowerCase(Locale.ROOT)) {
      case "true" -> Boolean.TRUE;
      case "false" -> Boolean.FALSE;
      default ->
          throw new IllegalStateException(
              "Cannot start: " + VERIFICATION_PROPERTY + " must be true or false");
    };
  }

  private static String format(AllowedDomains domains) {
    return domains.allowsAny() ? "any" : domains.format();
  }

  private Registration storeVerification(boolean on) {
    SettingValue<Boolean> before = verificationSetting();

    if (before.value().equals(Optional.of(on))) {
      return current();
    }

    if (on) {
      requireMail();
    }

    settings.put(LOCAL_EMAIL_VERIFICATION, Boolean.toString(on));
    recordVerification(before, false);
    return current();
  }

  private Registration removeVerification() {
    SettingValue<Boolean> before = verificationSetting();

    if (before.isStored()) {
      if (localEmailVerificationFallback() && !before.value().orElse(false)) {
        requireMail();
      }

      settings.remove(LOCAL_EMAIL_VERIFICATION);
      recordVerification(before, true);
    }

    return current();
  }

  private Registration store(RegistrationMode mode, AllowedDomains domains) {
    SettingValue<RegistrationMode> modeBefore = modeSetting();

    if (mode != null && !modeBefore.value().equals(Optional.of(mode))) {
      settings.put(MODE, mode.id());
      recordMode(modeBefore, false);
    }

    SettingValue<AllowedDomains> domainsBefore = domainsSetting();

    if (domains != null && !domainsBefore.value().orElseThrow().equals(domains)) {
      settings.put(DOMAINS, domains.format());
      recordDomains(domainsBefore, false);
    }

    return current();
  }

  private Registration removeMode() {
    SettingValue<RegistrationMode> before = modeSetting();

    if (before.isStored()) {
      if (before.fallback().isEmpty()) {
        throw new RefusedException(
            RefusedException.Reason.STATE,
            "no default to fall back to: "
                + MODE_PROPERTY
                + " is not set, so choose open or approval");
      }

      settings.remove(MODE);
      recordMode(before, true);
    }

    return current();
  }

  private Registration removeDomains() {
    SettingValue<AllowedDomains> before = domainsSetting();

    if (before.isStored()) {
      settings.remove(DOMAINS);
      recordDomains(before, true);
    }

    return current();
  }

  private void recordVerification(SettingValue<Boolean> before, boolean reset) {
    SettingValue<Boolean> after = verificationSetting();
    audit.record(
        SettingAudits.event(
            VERIFICATION_ACTION,
            TARGET,
            LOCAL_EMAIL_VERIFICATION,
            before,
            after,
            reset,
            String::valueOf));
  }

  private void recordMode(SettingValue<RegistrationMode> before, boolean reset) {
    SettingValue<RegistrationMode> after = modeSetting();
    audit.record(
        SettingAudits.event(ACTION, TARGET, MODE, before, after, reset, RegistrationMode::id));
  }

  private void recordDomains(SettingValue<AllowedDomains> before, boolean reset) {
    SettingValue<AllowedDomains> after = domainsSetting();
    audit.record(
        SettingAudits.event(
            ACTION, TARGET, DOMAINS, before, after, reset, RegistrationSettingServiceImpl::format));
  }
}
