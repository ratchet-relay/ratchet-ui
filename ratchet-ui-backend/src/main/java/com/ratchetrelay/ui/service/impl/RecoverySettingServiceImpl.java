package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.setting.SettingValue;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import com.ratchetrelay.ui.support.SettingAudits;
import java.util.Locale;
import java.util.Optional;

/**
 * The {@link RecoverySettingService}: the property read at start (a bad one stops it), the stored
 * value in the {@code setting} table, read at each use.
 */
public final class RecoverySettingServiceImpl implements RecoverySettingService {

    /** The property. */
    public static final String PROPERTY =
            RatchetUiConfiguration.PREFIX + ".recovery.clear-admins-default";

    private static final String ACTION = "settings.recovery";
    private static final String TARGET = "recovery";

    private final Boolean property;
    private final Database database;
    private final SettingRepository settings;
    private final AuditService audit;

    /**
     * @param ui the properties (the default admins override)
     * @param database the database
     * @param settings the setting table
     * @param audit the audit log
     * @throws IllegalStateException when the property is not true or false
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
        this.property = value == null || value.isBlank() ? null : parse(value.strip());
    }

    @Override
    public SettingValue<Boolean> clearAdminsByDefault() {
        Boolean stored = settings.get(CLEAR_ADMINS_DEFAULT).map(Boolean::valueOf).orElse(null);
        return SettingValue.of(stored, property, null);
    }

    @Override
    public void setClearAdminsByDefault(boolean value) {
        database.inTransaction(() -> {
            SettingValue<Boolean> before = clearAdminsByDefault();

            if (!before.value().equals(Optional.of(value))) {
                settings.put(CLEAR_ADMINS_DEFAULT, Boolean.toString(value));
                audit.record(
                        SettingAudits.event(
                                ACTION,
                                TARGET,
                                CLEAR_ADMINS_DEFAULT,
                                before,
                                clearAdminsByDefault(),
                                false,
                                String::valueOf));
            }

            return null;
        });
    }

    @Override
    public void reset() {
        database.inTransaction(() -> {
            SettingValue<Boolean> before = clearAdminsByDefault();

            if (before.isStored()) {
                if (before.fallback().isEmpty()) {
                    throw new RefusedException(
                            RefusedException.Reason.STATE,
                            "no default to fall back to: " + PROPERTY + " is not set");
                }

                settings.remove(CLEAR_ADMINS_DEFAULT);
                audit.record(
                        SettingAudits.event(
                                ACTION,
                                TARGET,
                                CLEAR_ADMINS_DEFAULT,
                                before,
                                clearAdminsByDefault(),
                                true,
                                String::valueOf));
            }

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
