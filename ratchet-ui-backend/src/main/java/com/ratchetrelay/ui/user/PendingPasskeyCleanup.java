package com.ratchetrelay.ui.user;

import com.ratchetrelay.ui.setup.SetupService;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.UnlockMethodRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Deletes passkeys whose enrolment was left half done more than a day ago: daily, next to the mail
 * links.
 */
final class PendingPasskeyCleanup {

    private static final Logger LOG = LoggerFactory.getLogger(PendingPasskeyCleanup.class);

    private final UnlockMethodRepository methods;
    private final Database database;
    private final SetupService setup;
    private final Clock clock;

    PendingPasskeyCleanup(
            UnlockMethodRepository methods, Database database, SetupService setup, Clock clock) {
        this.methods = methods;
        this.database = database;
        this.setup = setup;
        this.clock = clock;
    }

    @Scheduled(initialDelay = 3, fixedDelay = 24 * 60, timeUnit = TimeUnit.MINUTES)
    void run() {
        if (!database.isOpen() || !setup.isDone()) {
            return;
        }

        try {
            int deleted = methods.deletePendingBefore(clock.instant().minus(Duration.ofDays(1)));

            if (deleted > 0) {
                LOG.info("{} passkeys whose enrolment was not finished deleted", deleted);
            }
        } catch (RuntimeException e) {
            LOG.warn(
                    "Deleting unfinished passkeys failed; it runs again tomorrow: {}",
                    e.getClass().getName());
        }
    }
}
