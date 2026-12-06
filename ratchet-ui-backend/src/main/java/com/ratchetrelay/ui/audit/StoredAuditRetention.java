package com.ratchetrelay.ui.audit;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.SettingRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** The {@link AuditRetention} over the {@code setting} table. */
public final class StoredAuditRetention implements AuditRetention {

    private final Database database;
    private final SettingRepository settings;
    private final AuditLog audit;
    private final Clock clock;

    /**
     * @param database the database
     * @param settings the settings
     * @param audit the audit log
     * @param clock the clock
     */
    public StoredAuditRetention(
            Database database, SettingRepository settings, AuditLog audit, Clock clock) {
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
