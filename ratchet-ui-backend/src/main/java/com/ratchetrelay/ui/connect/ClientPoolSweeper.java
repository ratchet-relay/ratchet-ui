package com.ratchetrelay.ui.connect;

import java.time.Duration;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Closes clients unused for the idle time (property {@code ratchet.ui.cluster.idle-close-seconds},
 * 300 by default; a setting in U3c). Runs every {@code ratchet.ui.cluster.sweep-seconds} (30). The
 * session keeps its data key, so the next call builds a new client without a new unlock.
 */
public final class ClientPoolSweeper {

    private final ClientPool pool;
    private final Duration idle;

    /**
     * @param pool the pool
     * @param idle how long unused before a client closes
     */
    public ClientPoolSweeper(ClientPool pool, Duration idle) {
        this.pool = pool;
        this.idle = idle;
    }

    /** Closes the idle clients. */
    @Scheduled(
            initialDelayString = "${ratchet.ui.cluster.sweep-seconds:30}",
            fixedDelayString = "${ratchet.ui.cluster.sweep-seconds:30}",
            timeUnit = java.util.concurrent.TimeUnit.SECONDS)
    public void sweep() {
        pool.closeIdle(idle);
    }
}
