package com.ratchetrelay.ui.model.setting;

import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * The settings of access to clusters and certificates that UI admins change under {@code
 * /api/admin/settings}: each with its name in the {@code setting} table, the property that presets
 * it, its unit, bounds and default.
 */
public enum AccessSetting {

    /** How long a cluster client may stay unused before it closes. */
    IDLE_CLOSE(
            "cluster.idle-close-seconds",
            "clusterIdleCloseSeconds",
            "settings.idle-close",
            ChronoUnit.SECONDS,
            1,
            86_400,
            300),
    /** How long a user's rights on a cluster ({@code /me}) are cached. */
    RIGHTS_CACHE(
            "rights.cache-seconds",
            "rightsCacheSeconds",
            "settings.rights-cache",
            ChronoUnit.SECONDS,
            1,
            3_600,
            60),
    /** How long a stored proof of admin on {@code *} makes a UI admin. */
    ADMIN_PROOF(
            "admin.proof-hours",
            "adminProofHours",
            "settings.admin-proof",
            ChronoUnit.HOURS,
            1,
            720,
            24),
    /** How many days before its end a user's certificate shows in the pending indicator. */
    CERT_EXPIRY_WARNING_DAYS(
            "cert.expiry-warning-days",
            "certExpiryWarningDays",
            "settings.expiry-warning",
            ChronoUnit.DAYS,
            1,
            365,
            30);

    private final String key;
    private final String field;
    private final String auditAction;
    private final ChronoUnit unit;
    private final long min;
    private final long max;
    private final long defaultValue;

    AccessSetting(
            String key,
            String field,
            String auditAction,
            ChronoUnit unit,
            long min,
            long max,
            long defaultValue) {
        this.key = key;
        this.field = field;
        this.auditAction = auditAction;
        this.unit = unit;
        this.min = min;
        this.max = max;
        this.defaultValue = defaultValue;
    }

    /**
     * @return the name in the {@code setting} table, such as {@code admin.proof-hours}
     */
    public String key() {
        return key;
    }

    /**
     * @return the property that presets it: {@code ratchet.ui.} and the key
     */
    public String property() {
        return RatchetUiConfiguration.PREFIX + "." + key;
    }

    /**
     * @return the field name in the REST bodies
     */
    public String field() {
        return field;
    }

    /**
     * @return the audit action of a change
     */
    public String auditAction() {
        return auditAction;
    }

    /**
     * @return the lowest value
     */
    public long min() {
        return min;
    }

    /**
     * @return the highest value
     */
    public long max() {
        return max;
    }

    /**
     * @return the value when nothing sets it
     */
    public long defaultValue() {
        return defaultValue;
    }

    /**
     * @param value a value in this setting's unit
     * @return it as a duration
     */
    public Duration duration(long value) {
        return Duration.of(value, unit);
    }

    /**
     * @param value a value
     * @return whether it is within the bounds
     */
    public boolean allows(long value) {
        return value >= min && value <= max;
    }

    /**
     * @return the bounds and unit, for messages: {@code 1 to 720 hours}
     */
    public String range() {
        return min + " to " + max + " " + unit.toString().toLowerCase(Locale.ROOT);
    }
}
