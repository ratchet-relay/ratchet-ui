package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.setting.SettingValue;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.AuditRetentionService;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.support.SettingAudits;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * The {@link AuditRetentionService}: the property read at start (a bad one stops it), the stored
 * value in the {@code setting} table, read at each use.
 */
public final class AuditRetentionServiceImpl implements AuditRetentionService {

    /** The property. */
    public static final String PROPERTY = RatchetUiConfiguration.PREFIX + ".audit.retention-days";

    private static final String ACTION = "settings.audit-retention";
    private static final String TARGET = "audit";

    private final Integer property;
    private final Database database;
    private final SettingRepository settings;
    private final AuditService audit;
    private final Clock clock;

    /**
     * @param ui the properties (the default admins override)
     * @param database the database
     * @param settings the settings
     * @param audit the audit log
     * @param clock the clock
     * @throws IllegalStateException when the property is not a whole number of days within bounds
     */
    public AuditRetentionServiceImpl(
            RatchetUiConfiguration ui,
            Database database,
            SettingRepository settings,
            AuditService audit,
            Clock clock) {
        this.database = database;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
        String value = ui.audit().retentionDays();
        this.property =
                value == null || value.isBlank()
                        ? null
                        : parse(value.strip(), "Cannot start: " + PROPERTY);
    }

    @Override
    public int days() {
        return daysSetting().value().orElseThrow();
    }

    @Override
    public SettingValue<Integer> daysSetting() {
        Integer stored =
                settings.get(DAYS).map(v -> parse(v, "stored setting " + DAYS)).orElse(null);
        return SettingValue.of(stored, property, DEFAULT_DAYS);
    }

    @Override
    public void setDays(int days) {
        if (!allows(days)) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID,
                    "the audit retention is " + MIN_DAYS + " to " + MAX_DAYS + " days");
        }

        database.inTransaction(() -> {
            SettingValue<Integer> before = daysSetting();

            if (before.value().orElseThrow() != days) {
                settings.put(DAYS, Integer.toString(days));
                audit.record(
                        SettingAudits.event(
                                ACTION,
                                TARGET,
                                DAYS,
                                before,
                                daysSetting(),
                                false,
                                String::valueOf));
            }

            return null;
        });
    }

    @Override
    public void resetDays() {
        database.inTransaction(() -> {
            SettingValue<Integer> before = daysSetting();

            if (before.isStored()) {
                settings.remove(DAYS);
                audit.record(
                        SettingAudits.event(
                                ACTION,
                                TARGET,
                                DAYS,
                                before,
                                daysSetting(),
                                true,
                                String::valueOf));
            }

            return null;
        });
    }

    @Override
    public int deleteExpired() {
        int days = days();
        Instant cut = clock.instant().minus(Duration.ofDays(days));
        return database.inTransaction(() -> {
            int deleted = audit.deleteBefore(cut);

            if (deleted > 0) {
                audit.record(
                        AuditEvent.builder("audit.retention", AuditOutcome.OK)
                                .target("audit")
                                .detail("deleted", Integer.toString(deleted))
                                .detail("days", Integer.toString(days))
                                .build());
            }

            return deleted;
        });
    }

    private static boolean allows(int days) {
        return days >= MIN_DAYS && days <= MAX_DAYS;
    }

    private static int parse(String value, String where) {
        int parsed;

        try {
            parsed = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    where + " must be a whole number of days, " + MIN_DAYS + " to " + MAX_DAYS);
        }

        if (!allows(parsed)) {
            throw new IllegalStateException(where + " must be " + MIN_DAYS + " to " + MAX_DAYS);
        }

        return parsed;
    }
}
