package com.ratchetrelay.ui.setup;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.audit.AuditEvent;
import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.audit.AuditOutcome;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.SettingRepository;
import java.util.Locale;
import java.util.Optional;
import org.springframework.core.env.Environment;

/**
 * The {@link RecoverySettings}: the preset read at start (a bad one stops it), else the {@code
 * setting} table.
 */
public final class StoredRecoverySettings implements RecoverySettings {

    /** The property. */
    public static final String PROPERTY = "ratchet.ui.recovery.clear-admins-default";

    private final Boolean preset;
    private final Database database;
    private final SettingRepository settings;
    private final AuditLog audit;

    /**
     * @param environment the environment (the preset)
     * @param database the database
     * @param settings the setting table
     * @param audit the audit log
     * @throws IllegalStateException when the preset is not true or false
     */
    public StoredRecoverySettings(
            Environment environment,
            Database database,
            SettingRepository settings,
            AuditLog audit) {
        this.database = database;
        this.settings = settings;
        this.audit = audit;
        String value = environment.getProperty(PROPERTY);
        this.preset = value == null || value.isBlank() ? null : parse(value.strip());
    }

    @Override
    public Optional<Boolean> clearAdminsByDefault() {
        if (preset != null) {
            return Optional.of(preset);
        }

        return database.isOpen()
                ? settings.get(CLEAR_ADMINS_DEFAULT).map(Boolean::valueOf)
                : Optional.empty();
    }

    @Override
    public boolean isPreset() {
        return preset != null;
    }

    @Override
    public void setClearAdminsByDefault(boolean value) {
        if (preset != null) {
            throw new RefusedException(RefusedException.Reason.PRESET, "set by " + PROPERTY);
        }

        database.inTransaction(() -> {
            settings.put(CLEAR_ADMINS_DEFAULT, Boolean.toString(value));
            audit.record(
                    AuditEvent.builder("settings.recovery", AuditOutcome.OK)
                            .target("recovery")
                            .detail("clear-admins-default", Boolean.toString(value))
                            .build());
            return null;
        });
    }

    private static Boolean parse(String value) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "true" -> Boolean.TRUE;
            case "false" -> Boolean.FALSE;
            default ->
                    throw new IllegalStateException(
                            "Cannot start: " + PROPERTY + " must be true or false");
        };
    }
}
