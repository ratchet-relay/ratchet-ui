package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.setting.AdminSettingsRequest;
import com.ratchetrelay.ui.dto.setting.AdminSettingsResponse;
import com.ratchetrelay.ui.dto.setting.AllowedDomainsRequest;
import com.ratchetrelay.ui.dto.setting.AllowedDomainsResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.setting.AccessSetting;
import com.ratchetrelay.ui.model.setting.SettingValue;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.AuditRetentionService;
import com.ratchetrelay.ui.service.LockoutGuardService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The UI settings after setup, for UI admins: the allowed e-mail domains ({@code
 * /api/admin/domains}) and the rest ({@code /api/admin/settings}): registration mode, whether local
 * accounts need a confirmed e-mail address, whether recovery clears the admins by default, the
 * audit retention, and the access times, session certificate lifetime and issuer banner ({@link
 * AccessSetting}). A property gives a setting's default; an admin's value is stored and wins; a
 * reset deletes it. The same services and rules as wizard; each change and reset audited. A change
 * to the domains or the verification that would stop the admin making it from signing in is refused
 * ({@link LockoutGuardService}); a recovery session may use these routes too, without that guard.
 */
@RestController
@RequestMapping("/api/admin")
@Tag(
    name = "Admin settings",
    description =
        "The allowed e-mail domains and the UI settings; a property gives a default, an admin's"
            + " value wins, a reset deletes it.")
public class AdminSettingsController {

  private static final String REGISTRATION_MODE = "registrationMode";
  private static final String LOCAL_VERIFICATION = "localEmailVerification";
  private static final String RECOVERY_CLEAR = "recoveryClearAdminsDefault";
  private static final String AUDIT_RETENTION = "auditRetentionDays";

  private final RegistrationSettingService registration;
  private final RecoverySettingService recovery;
  private final AuditRetentionService retention;
  private final AccessSettingService access;
  private final LockoutGuardService guard;

  AdminSettingsController(
      RegistrationSettingService registration,
      RecoverySettingService recovery,
      AuditRetentionService retention,
      AccessSettingService access,
      LockoutGuardService guard) {
    this.guard = guard;
    this.registration = registration;
    this.recovery = recovery;
    this.retention = retention;
    this.access = access;
  }

  /** The allowed e-mail domains (empty: any), their source and default. */
  @GetMapping("/domains")
  @Operation(summary = "The allowed e-mail domains")
  @ApiResponse(responseCode = "200", description = "The domains (empty: any), source and default.")
  AllowedDomainsResponse domains() {
    return AllowedDomainsResponse.of(registration.current().allowedDomainsSetting());
  }

  /**
   * Stores the allowed e-mail domains; narrowing the list shuts out those outside it at their next
   * sign-in.
   */
  @PutMapping("/domains")
  @Operation(
      summary = "Set the allowed e-mail domains",
      description = "Narrowing the list shuts out those outside it at their next sign-in.")
  @ApiResponse(responseCode = "200", description = "The domains as stored.")
  @ApiResponse(responseCode = "400", description = "`invalid`.")
  @ApiResponse(
      responseCode = "409",
      description = "`locks-you-out`: the caller could not sign in any more.")
  AllowedDomainsResponse setDomains(@RequestBody AllowedDomainsRequest body) {
    if (body.allowedDomains() == null) {
      throw new RefusedException(
          RefusedException.Reason.INVALID, "allowedDomains is needed (empty for any)");
    }

    AllowedDomains domains;

    try {
      domains = AllowedDomains.of(body.allowedDomains());
    } catch (IllegalArgumentException e) {
      throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
    }

    Optional<Long> caller = guarded();

    if (caller.isPresent()) {
      guard.checkDomains(caller.get(), domains);
    }

    registration.set(null, domains);
    return domains();
  }

  /** Resets the allowed e-mail domains: the property applies again, else any. */
  @DeleteMapping("/domains")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "Reset the allowed e-mail domains",
      description = "The property applies again, else any domain.")
  @ApiResponse(responseCode = "204", description = "Reset.")
  @ApiResponse(
      responseCode = "409",
      description = "`locks-you-out`: the caller could not sign in any more.")
  void resetDomains() {
    SettingValue<AllowedDomains> now = registration.current().allowedDomainsSetting();

    Optional<Long> caller = guarded();

    if (now.isStored() && caller.isPresent()) {
      guard.checkDomains(caller.get(), now.fallback().orElseGet(AllowedDomains::any));
    }

    registration.resetDomains();
  }

  /** The settings, the source of each and what each falls back to on a reset. */
  @GetMapping("/settings")
  @Operation(summary = "The UI settings")
  @ApiResponse(
      responseCode = "200",
      description = "Each setting, its source and what it falls back to on a reset.")
  AdminSettingsResponse settings() {
    Registration r = registration.current();
    SettingValue<Boolean> clear = recovery.clearAdminsByDefault();
    SettingValue<Integer> days = retention.daysSetting();
    Map<AccessSetting, SettingValue<Long>> times = access.settings();
    Map<String, String> sources = new LinkedHashMap<>();
    Map<String, Object> defaults = new LinkedHashMap<>();
    sources.put(REGISTRATION_MODE, r.modeSetting().source().id());
    defaults.put(
        REGISTRATION_MODE, r.modeSetting().fallback().map(RegistrationMode::id).orElse(null));
    sources.put(LOCAL_VERIFICATION, r.localEmailVerificationSetting().source().id());
    defaults.put(LOCAL_VERIFICATION, r.localEmailVerificationSetting().fallback().orElse(false));
    sources.put(RECOVERY_CLEAR, clear.source().id());
    defaults.put(RECOVERY_CLEAR, clear.fallback().orElse(null));
    sources.put(AUDIT_RETENTION, days.source().id());
    defaults.put(AUDIT_RETENTION, days.fallback().orElse(null));

    for (Map.Entry<AccessSetting, SettingValue<Long>> e : times.entrySet()) {
      sources.put(e.getKey().field(), e.getValue().source().id());
      defaults.put(e.getKey().field(), e.getValue().fallback().orElse(null));
    }

    return new AdminSettingsResponse(
        r.mode().map(RegistrationMode::id).orElse(null),
        r.localEmailVerification(),
        clear.value().orElse(null),
        days.value().orElseThrow(),
        times.get(AccessSetting.IDLE_CLOSE).value().orElseThrow(),
        times.get(AccessSetting.RIGHTS_CACHE).value().orElseThrow(),
        times.get(AccessSetting.ADMIN_PROOF).value().orElseThrow(),
        times.get(AccessSetting.SESSION_CERT_MINUTES).value().orElseThrow(),
        times.get(AccessSetting.ISSUER_BANNER_DAYS).value().orElseThrow(),
        sources,
        defaults);
  }

  /**
   * Stores the settings given and resets those named in {@code reset}; those left out stay. Every
   * value and name is checked before any is saved. A value equal to the one in force is no change:
   * nothing is stored, so a setting a property gives keeps following it.
   */
  @PutMapping("/settings")
  @Operation(
      summary = "Change the UI settings",
      description =
          "Stores those given and resets those named in `reset`; those left out stay. Every value"
              + " is checked before any is saved.")
  @ApiResponse(responseCode = "200", description = "The settings as they are now.")
  @ApiResponse(
      responseCode = "400",
      description = "`invalid`: a value, or a reset of an unknown or also given field.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`state` (a reset with no default to fall back to), `not-available` (verification needs"
              + " mail), `locks-you-out`.")
  AdminSettingsResponse setSettings(@RequestBody AdminSettingsRequest body) {
    RegistrationMode mode;

    try {
      mode =
          body.registrationMode() == null ? null : RegistrationMode.fromId(body.registrationMode());
    } catch (IllegalArgumentException e) {
      throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
    }

    Integer days = body.auditRetentionDays();

    if (days != null
        && (days < AuditRetentionService.MIN_DAYS || days > AuditRetentionService.MAX_DAYS)) {
      throw new RefusedException(
          RefusedException.Reason.INVALID,
          AUDIT_RETENTION
              + " is "
              + AuditRetentionService.MIN_DAYS
              + " to "
              + AuditRetentionService.MAX_DAYS);
    }

    Map<AccessSetting, Long> times = new EnumMap<>(AccessSetting.class);
    put(times, AccessSetting.IDLE_CLOSE, body.clusterIdleCloseSeconds());
    put(times, AccessSetting.RIGHTS_CACHE, body.rightsCacheSeconds());
    put(times, AccessSetting.ADMIN_PROOF, body.adminProofHours());
    put(times, AccessSetting.SESSION_CERT_MINUTES, body.sessionCertMinutes());
    put(times, AccessSetting.ISSUER_BANNER_DAYS, body.issuerBannerDays());

    for (Map.Entry<AccessSetting, Long> e : times.entrySet()) {
      if (!e.getKey().allows(e.getValue())) {
        throw new RefusedException(
            RefusedException.Reason.INVALID, e.getKey().field() + " is " + e.getKey().range());
      }
    }

    Set<String> given = new HashSet<>();

    if (mode != null) {
      given.add(REGISTRATION_MODE);
    }

    if (body.localEmailVerification() != null) {
      given.add(LOCAL_VERIFICATION);
    }

    if (body.recoveryClearAdminsDefault() != null) {
      given.add(RECOVERY_CLEAR);
    }

    if (days != null) {
      given.add(AUDIT_RETENTION);
    }

    for (AccessSetting a : times.keySet()) {
      given.add(a.field());
    }

    Set<String> resets = resets(body.reset(), given);
    checkResettable(resets);
    Registration before = registration.current();
    boolean verificationAfter =
        body.localEmailVerification() != null
            ? body.localEmailVerification()
            : resets.contains(LOCAL_VERIFICATION)
                ? registration.localEmailVerificationFallback()
                : before.localEmailVerification();

    Optional<Long> caller = guarded();

    if (verificationAfter && !before.localEmailVerification() && caller.isPresent()) {
      guard.checkLocalEmailVerification(caller.get(), true);
    }

    // First: turning it on needs mail on, and a refusal then leaves every other field as it
    // was.
    if (body.localEmailVerification() != null) {
      registration.setLocalEmailVerification(body.localEmailVerification());
    }

    if (resets.contains(LOCAL_VERIFICATION)) {
      registration.resetLocalEmailVerification();
    }

    if (mode != null) {
      registration.set(mode, null);
    }

    if (body.recoveryClearAdminsDefault() != null) {
      recovery.setClearAdminsByDefault(body.recoveryClearAdminsDefault());
    }

    if (days != null) {
      retention.setDays(days);
    }

    if (!times.isEmpty()) {
      access.change(times);
    }

    if (resets.contains(REGISTRATION_MODE)) {
      registration.resetMode();
    }

    if (resets.contains(RECOVERY_CLEAR)) {
      recovery.reset();
    }

    if (resets.contains(AUDIT_RETENTION)) {
      retention.resetDays();
    }

    Set<AccessSetting> accessResets = EnumSet.noneOf(AccessSetting.class);

    for (AccessSetting a : AccessSetting.values()) {
      if (resets.contains(a.field())) {
        accessResets.add(a);
      }
    }

    if (!accessResets.isEmpty()) {
      access.reset(accessResets);
    }

    return settings();
  }

  /** The names in {@code reset}, checked: each a field, none also given a value. */
  private static Set<String> resets(List<String> names, Set<String> given) {
    Set<String> out = new LinkedHashSet<>();

    if (names == null) {
      return out;
    }

    Set<String> known =
        new HashSet<>(
            List.of(REGISTRATION_MODE, LOCAL_VERIFICATION, RECOVERY_CLEAR, AUDIT_RETENTION));

    for (AccessSetting a : AccessSetting.values()) {
      known.add(a.field());
    }

    for (String name : names) {
      if (name == null || !known.contains(name)) {
        throw new RefusedException(
            RefusedException.Reason.INVALID, "reset names an unknown field: " + name);
      }

      if (given.contains(name)) {
        throw new RefusedException(
            RefusedException.Reason.INVALID, name + " is both given and reset");
      }

      out.add(name);
    }

    return out;
  }

  /**
   * Refuses, before anything is saved, a reset that would leave no value: a stored registration
   * mode or recovery default that no property backs.
   */
  private void checkResettable(Set<String> resets) {
    SettingValue<RegistrationMode> mode = registration.current().modeSetting();

    if (resets.contains(REGISTRATION_MODE) && mode.isStored() && mode.fallback().isEmpty()) {
      throw new RefusedException(
          RefusedException.Reason.STATE, REGISTRATION_MODE + " has no default to fall back to");
    }

    SettingValue<Boolean> clear = recovery.clearAdminsByDefault();

    if (resets.contains(RECOVERY_CLEAR) && clear.isStored() && clear.fallback().isEmpty()) {
      throw new RefusedException(
          RefusedException.Reason.STATE, RECOVERY_CLEAR + " has no default to fall back to");
    }
  }

  /** The admin the lock-out guard protects; none for a recovery session. */
  private static Optional<Long> guarded() {
    return Sessions.guardedUser(SecurityContextHolder.getContext().getAuthentication());
  }

  private static void put(Map<AccessSetting, Long> into, AccessSetting setting, Long value) {
    if (value != null) {
      into.put(setting, value);
    }
  }
}
