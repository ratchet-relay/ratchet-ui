package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.setting.AdminSettingsRequest;
import com.ratchetrelay.ui.dto.setting.AdminSettingsResponse;
import com.ratchetrelay.ui.dto.setting.AllowedDomainsRequest;
import com.ratchetrelay.ui.dto.setting.AllowedDomainsResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.setting.AccessSetting;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.AuditRetentionService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.support.AccessTimes;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The UI settings after setup, for UI admins: the allowed e-mail domains ({@code
 * /api/admin/domains}) and the rest ({@code /api/admin/settings}): registration mode, whether
 * recovery clears the admins by default, the audit retention, and the access times and the
 * certificate expiry warning ({@link AccessSetting}). The same services and rules as wizard steps 6
 * and 7; each change audited.
 */
@RestController
@RequestMapping("/api/admin")
public class AdminSettingsController {

    private final RegistrationSettingService registration;
    private final RecoverySettingService recovery;
    private final AuditRetentionService retention;
    private final AccessSettingService access;

    AdminSettingsController(
            RegistrationSettingService registration,
            RecoverySettingService recovery,
            AuditRetentionService retention,
            AccessSettingService access) {
        this.registration = registration;
        this.recovery = recovery;
        this.retention = retention;
        this.access = access;
    }

    /** The allowed e-mail domains (empty: any). */
    @GetMapping("/domains")
    AllowedDomainsResponse domains() {
        Registration r = registration.current();
        return new AllowedDomainsResponse(r.allowedDomains().domains(), r.domainsPreset());
    }

    /**
     * Replaces the allowed e-mail domains; narrowing the list shuts out those outside it at their
     * next sign-in.
     */
    @PutMapping("/domains")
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

        registration.set(null, domains);
        return domains();
    }

    /** The settings, and which of them properties set. */
    @GetMapping("/settings")
    AdminSettingsResponse settings() {
        Registration r = registration.current();
        List<String> presets = new ArrayList<>();

        if (r.modePreset()) {
            presets.add("registrationMode");
        }

        if (recovery.isPreset()) {
            presets.add("recoveryClearAdminsDefault");
        }

        for (AccessSetting a : access.presets()) {
            presets.add(a.field());
        }

        AccessTimes times = access.current();
        return new AdminSettingsResponse(
                r.mode().map(RegistrationMode::id).orElse(null),
                recovery.clearAdminsByDefault().orElse(null),
                retention.days(),
                times.value(AccessSetting.IDLE_CLOSE),
                times.value(AccessSetting.RIGHTS_CACHE),
                times.value(AccessSetting.ADMIN_PROOF),
                times.value(AccessSetting.CERT_EXPIRY_WARNING_DAYS),
                presets);
    }

    /**
     * Changes the settings given; those left out stay. Every value is checked before any is saved.
     * A value a property sets may be repeated, not changed ({@code preset} 409).
     */
    @PutMapping("/settings")
    AdminSettingsResponse setSettings(@RequestBody AdminSettingsRequest body) {
        RegistrationMode mode;

        try {
            mode =
                    body.registrationMode() == null
                            ? null
                            : RegistrationMode.fromId(body.registrationMode());
        } catch (IllegalArgumentException e) {
            throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
        }

        Integer days = body.auditRetentionDays();

        if (days != null
                && (days < AuditRetentionService.MIN_DAYS
                        || days > AuditRetentionService.MAX_DAYS)) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID,
                    "auditRetentionDays is "
                            + AuditRetentionService.MIN_DAYS
                            + " to "
                            + AuditRetentionService.MAX_DAYS);
        }

        Map<AccessSetting, Long> times = new EnumMap<>(AccessSetting.class);
        put(times, AccessSetting.IDLE_CLOSE, body.clusterIdleCloseSeconds());
        put(times, AccessSetting.RIGHTS_CACHE, body.rightsCacheSeconds());
        put(times, AccessSetting.ADMIN_PROOF, body.adminProofHours());
        put(times, AccessSetting.CERT_EXPIRY_WARNING_DAYS, body.certExpiryWarningDays());
        AccessTimes currentTimes = access.current();

        for (Map.Entry<AccessSetting, Long> e : times.entrySet()) {
            if (!e.getKey().allows(e.getValue())) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID,
                        e.getKey().field() + " is " + e.getKey().range());
            }

            if (access.presets().contains(e.getKey())
                    && currentTimes.value(e.getKey()) != e.getValue()) {
                throw new RefusedException(
                        RefusedException.Reason.PRESET,
                        e.getKey().field() + " is set by " + e.getKey().property());
            }
        }

        Registration current = registration.current();

        if (mode != null && current.modePreset() && current.mode().orElse(null) != mode) {
            throw new RefusedException(
                    RefusedException.Reason.PRESET, "the registration mode is set by a property");
        }

        Boolean clear = body.recoveryClearAdminsDefault();
        Optional<Boolean> currentClear = recovery.clearAdminsByDefault();
        boolean clearChanges = clear != null && !currentClear.equals(Optional.of(clear));

        if (clearChanges && recovery.isPreset()) {
            throw new RefusedException(
                    RefusedException.Reason.PRESET,
                    "whether recovery clears the admins is set by a property");
        }

        if (mode != null && current.mode().orElse(null) != mode) {
            registration.set(mode, null);
        }

        if (clearChanges) {
            recovery.setClearAdminsByDefault(clear);
        }

        if (days != null && days != retention.days()) {
            retention.setDays(days);
        }

        if (!times.isEmpty()) {
            access.change(times);
        }

        return settings();
    }

    private static void put(Map<AccessSetting, Long> into, AccessSetting setting, Long value) {
        if (value != null) {
            into.put(setting, value);
        }
    }
}
