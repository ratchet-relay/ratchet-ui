package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.AuditRetentionService;
import com.ratchetrelay.ui.service.AuditService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** The {@link AuditRetentionService} over the {@code setting} table. */
public final class AuditRetentionServiceImpl implements AuditRetentionService {

    private final Database database;
    private final SettingRepository settings;
    private final AuditService audit;
    private final Clock clock;

    /**
     * @param database the database
     * @param settings the settings
     * @param audit the audit log
     * @param clock the clock
     */
    public AuditRetentionServiceImpl(
            Database database, SettingRepository settings, AuditService audit, Clock clock) {
        this.database = database;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public int days() {
        if (!database.isOpen()) {
            return DEFAULT_DAYS;
        }

        return settings.get(DAYS).map(Integer::parseInt).orElse(DEFAULT_DAYS);
    }

    @Override
    public void setDays(int days) {
        if (days < MIN_DAYS || days > MAX_DAYS) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID,
                    "the audit retention is " + MIN_DAYS + " to " + MAX_DAYS + " days");
        }

        database.inTransaction(() -> {
            settings.put(DAYS, Integer.toString(days));
            audit.record(
                    AuditEvent.builder("settings.audit-retention", AuditOutcome.OK)
                            .target("audit")
                            .detail("days", Integer.toString(days))
                            .build());
            return null;
        });
    }

    @Override
    public int deleteExpired() {
        if (!database.isOpen()) {
            return 0;
        }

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
}
