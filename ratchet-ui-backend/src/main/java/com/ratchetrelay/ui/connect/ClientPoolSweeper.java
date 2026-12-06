package com.ratchetrelay.ui.connect;

import org.springframework.scheduling.annotation.Scheduled;

/**
 * Closes clients unused for the idle time (the setting {@link AccessSetting#IDLE_CLOSE}, read at
 * each sweep). Runs every {@code ratchet.ui.cluster.sweep-seconds} (30). The session keeps its data
 * key, so the next call builds a new client without a new unlock.
 */
public final class ClientPoolSweeper {

    private final ClientPool pool;
    private final AccessSettings settings;

    /**
     * @param pool the pool
     * @param settings the settings (how long unused before a client closes)
     */
    public ClientPoolSweeper(ClientPool pool, AccessSettings settings) {
        this.pool = pool;
        this.settings = settings;
    }

    /** Closes the idle clients. */
    @Scheduled(
            initialDelayString = "${ratchet.ui.cluster.sweep-seconds:30}",
            fixedDelayString = "${ratchet.ui.cluster.sweep-seconds:30}",
            timeUnit = java.util.concurrent.TimeUnit.SECONDS)
    public void sweep() {
        pool.closeIdle(settings.current().idleClose());
    }
}
