package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.audit.AuditRetention;
import com.ratchetrelay.ui.setup.RecoverySettings;
import com.ratchetrelay.ui.user.AllowedDomains;
import com.ratchetrelay.ui.user.Registration;
import com.ratchetrelay.ui.user.RegistrationMode;
import com.ratchetrelay.ui.user.RegistrationSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The UI settings after setup, for UI admins: the allowed e-mail domains ({@code
 * /api/admin/domains}) and the rest ({@code /api/admin/settings}): registration mode, whether
 * recovery clears the admins by default, the audit retention. The same services and rules as wizard
 * steps 6 and 7; each change audited.
 */
@RestController
@RequestMapping("/api/admin")
public class AdminSettingsController {

    private final RegistrationSettings registration;
    private final RecoverySettings recovery;
    private final AuditRetention retention;

    AdminSettingsController(
            RegistrationSettings registration,
            RecoverySettings recovery,
            AuditRetention retention) {
        this.registration = registration;
        this.recovery = recovery;
        this.retention = retention;
    }

    /** The allowed e-mail domains (empty: any). */
    @GetMapping("/domains")
    DomainsResponse domains() {
        Registration r = registration.current();
        return new DomainsResponse(r.allowedDomains().domains(), r.domainsPreset());
    }

    /**
     * Replaces the allowed e-mail domains; narrowing the list shuts out those outside it at their
     * next sign-in.
     */
    @PutMapping("/domains")
    DomainsResponse setDomains(@RequestBody DomainsRequest body) {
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
    SettingsResponse settings() {
        Registration r = registration.current();
        List<String> presets = new ArrayList<>();

        if (r.modePreset()) {
            presets.add("registrationMode");
        }

        if (recovery.isPreset()) {
            presets.add("recoveryClearAdminsDefault");
        }

        return new SettingsResponse(
                r.mode().map(RegistrationMode::id).orElse(null),
                recovery.clearAdminsByDefault().orElse(null),
                retention.days(),
                presets);
    }

    /**
     * Changes the settings given; those left out stay. Every value is checked before any is saved.
     * A value a property sets may be repeated, not changed ({@code preset} 409).
     */
    @PutMapping("/settings")
    SettingsResponse setSettings(@RequestBody SettingsRequest body) {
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

        if (days != null && (days < AuditRetention.MIN_DAYS || days > AuditRetention.MAX_DAYS)) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID,
                    "auditRetentionDays is "
                            + AuditRetention.MIN_DAYS
                            + " to "
                            + AuditRetention.MAX_DAYS);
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

        return settings();
    }

    /** {@code PUT /api/admin/domains} input. */
    record DomainsRequest(List<String> allowedDomains) {}

    /** The allowed domains; {@code preset}: set by a property. */
    record DomainsResponse(List<String> allowedDomains, boolean preset) {}

    /** {@code PUT /api/admin/settings} input; a field left out stays. */
    record SettingsRequest(
            String registrationMode,
            Boolean recoveryClearAdminsDefault,
            Integer auditRetentionDays) {}

    /** The settings; {@code presets} names the fields properties set. */
    record SettingsResponse(
            String registrationMode,
            Boolean recoveryClearAdminsDefault,
            int auditRetentionDays,
            List<String> presets) {}
}
