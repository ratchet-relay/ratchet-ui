package com.ratchetrelay.ui.audit;

import com.ratchetrelay.ui.setup.SetupService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Runs {@link AuditRetention#deleteExpired()} a minute after start, then once a day, once setup is
 * finished.
 */
final class AuditRetentionSchedule {

    private static final Logger LOG = LoggerFactory.getLogger(AuditRetentionSchedule.class);

    private final AuditRetention retention;
    private final SetupService setup;

    AuditRetentionSchedule(AuditRetention retention, SetupService setup) {
        this.retention = retention;
        this.setup = setup;
    }

    @Scheduled(initialDelay = 1, fixedDelay = 24 * 60, timeUnit = TimeUnit.MINUTES)
    void run() {
        if (!setup.isDone()) {
            return;
        }

        try {
            int deleted = retention.deleteExpired();

            if (deleted > 0) {
                LOG.info(
                        "Audit retention: {} events older than {} days deleted",
                        deleted,
                        retention.days());
            }
        } catch (RuntimeException e) {
            LOG.warn("Audit retention: the delete failed; it runs again tomorrow", e);
        }
    }
}
