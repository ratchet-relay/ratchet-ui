package com.ratchetrelay.ui.job;

import com.ratchetrelay.ui.config.ClientPool;
import com.ratchetrelay.ui.model.setting.AccessSetting;
import com.ratchetrelay.ui.service.AccessSettingService;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Closes clients unused for the idle time (the setting {@link AccessSetting#IDLE_CLOSE}, read at
 * each sweep). Runs every {@code ratchet.ui.cluster.sweep-seconds} (30). The session keeps its data
 * key, so the next call builds a new client without a new unlock.
 */
public final class ClientPoolSweepJob {

  private final ClientPool pool;
  private final AccessSettingService settings;

  /**
   * @param pool the pool
   * @param settings the settings (how long unused before a client closes)
   */
  public ClientPoolSweepJob(ClientPool pool, AccessSettingService settings) {
    this.pool = pool;
    this.settings = settings;
  }

  /** Closes the idle clients. */
  @Scheduled(
      initialDelayString = "${ratchet.ui.cluster.sweep-seconds:30}",
      fixedDelayString = "${ratchet.ui.cluster.sweep-seconds:30}",
      timeUnit = java.util.concurrent.TimeUnit.SECONDS)
  public void sweep() {
    // Nothing to sweep, and no setting to read before the database opens.
    if (pool.size() == 0) {
      return;
    }

    pool.closeIdle(settings.current().idleClose());
  }
}
