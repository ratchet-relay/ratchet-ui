package com.ratchetrelay.ui.job;

import com.ratchetrelay.ui.service.AuditRetentionService;
import com.ratchetrelay.ui.service.SetupService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Runs {@link AuditRetentionService#deleteExpired()} a minute after start, then once a day, once
 * setup is finished.
 */
public final class AuditRetentionJob {

    private static final Logger LOG = LoggerFactory.getLogger(AuditRetentionJob.class);

    private final AuditRetentionService retention;
    private final SetupService setup;

    public AuditRetentionJob(AuditRetentionService retention, SetupService setup) {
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
