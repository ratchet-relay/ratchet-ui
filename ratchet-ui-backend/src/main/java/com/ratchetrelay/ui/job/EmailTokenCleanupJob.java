package com.ratchetrelay.ui.job;

import com.ratchetrelay.ui.service.EmailAddressService;
import com.ratchetrelay.ui.service.SetupService;
import java.time.Clock;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Deletes the links sent by mail that stopped working, and the unused local accounts whose address
 * was not confirmed within 7 days: two minutes after start, then once a day.
 */
public final class EmailTokenCleanupJob {

  private static final Logger LOG = LoggerFactory.getLogger(EmailTokenCleanupJob.class);

  private final EmailAddressService emails;
  private final SetupService setup;
  private final Clock clock;

  public EmailTokenCleanupJob(EmailAddressService emails, SetupService setup, Clock clock) {
    this.emails = emails;
    this.setup = setup;
    this.clock = clock;
  }

  @Scheduled(initialDelay = 2, fixedDelay = 24 * 60, timeUnit = TimeUnit.MINUTES)
  void run() {
    if (!setup.setupModeEnded()) {
      return;
    }

    try {
      int deleted = emails.deleteExpiredLinks(clock.instant());

      if (deleted > 0) {
        LOG.info("{} expired mail links deleted", deleted);
      }

      int accounts = emails.deleteUnusedUnconfirmed(clock.instant());

      if (accounts > 0) {
        LOG.info("{} unused local accounts with an unconfirmed address deleted", accounts);
      }
    } catch (RuntimeException e) {
      LOG.warn(
          "Deleting expired mail links or unconfirmed accounts failed; it runs again tomorrow: {}",
          e.getClass().getName());
    }
  }
}
