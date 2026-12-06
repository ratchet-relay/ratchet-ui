package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import java.util.Locale;
import java.util.Optional;

/**
 * The {@link RecoverySettingService}: the preset read at start (a bad one stops it), else the
 * {@code setting} table.
 */
public final class RecoverySettingServiceImpl implements RecoverySettingService {

    /** The property. */
    public static final String PROPERTY =
            RatchetUiConfiguration.PREFIX + ".recovery.clear-admins-default";

    private final Boolean preset;
    private final Database database;
    private final SettingRepository settings;
    private final AuditService audit;

    /**
     * @param ui the properties (the preset)
     * @param database the database
     * @param settings the setting table
     * @param audit the audit log
     * @throws IllegalStateException when the preset is not true or false
     */
    public RecoverySettingServiceImpl(
            RatchetUiConfiguration ui,
            Database database,
            SettingRepository settings,
            AuditService audit) {
        this.database = database;
        this.settings = settings;
        this.audit = audit;
        String value = ui.recovery().clearAdminsDefault();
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
