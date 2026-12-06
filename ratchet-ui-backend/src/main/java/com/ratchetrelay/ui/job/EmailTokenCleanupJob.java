package com.ratchetrelay.ui.job;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.repository.EmailTokenRepository;
import com.ratchetrelay.ui.service.SetupService;
import java.time.Clock;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Deletes the links sent by mail that stopped working: two minutes after start, then once a day.
 */
public final class EmailTokenCleanupJob {

    private static final Logger LOG = LoggerFactory.getLogger(EmailTokenCleanupJob.class);

    private final EmailTokenRepository tokens;
    private final Database database;
    private final SetupService setup;
    private final Clock clock;

    public EmailTokenCleanupJob(
            EmailTokenRepository tokens, Database database, SetupService setup, Clock clock) {
        this.tokens = tokens;
        this.database = database;
        this.setup = setup;
        this.clock = clock;
    }

    @Scheduled(initialDelay = 2, fixedDelay = 24 * 60, timeUnit = TimeUnit.MINUTES)
    void run() {
        if (!database.isOpen() || !setup.isDone()) {
            return;
        }

        try {
            int deleted = tokens.deleteExpired(clock.instant());

            if (deleted > 0) {
                LOG.info("{} expired mail links deleted", deleted);
            }
        } catch (RuntimeException e) {
            LOG.warn(
                    "Deleting expired mail links failed; it runs again tomorrow: {}",
                    e.getClass().getName());
        }
    }
}
