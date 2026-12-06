package com.ratchetrelay.ui.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Counts failed attempts per client address in a sliding window; at the limit, the client waits.
 */
public final class FailureLimiter {

    private static final int MAX_CLIENTS = 10_000;

    private final Clock clock;
    private final int limit;
    private final Duration window;
    private final ReentrantLock lock = new ReentrantLock();
    private final Map<String, ArrayDeque<Instant>> failures = new HashMap<>();

    /**
     * @param clock the clock
     * @param limit failures allowed in a window
     * @param window the window
     */
    public FailureLimiter(Clock clock, int limit, Duration window) {
        this.clock = clock;
        this.limit = limit;
        this.window = window;
    }

    /**
     * Whether a client may try again.
     *
     * @param client the client address
     * @return false when it reached the limit in the window
     */
    public boolean allowed(String client) {
        lock.lock();

        try {
            ArrayDeque<Instant> times = failures.get(client);

            if (times == null) {
                return true;
            }

            prune(times, clock.instant());

            if (times.isEmpty()) {
                failures.remove(client);
                return true;
            }

            return times.size() < limit;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Records a failure.
     *
     * @param client the client address
     */
    public void failed(String client) {
        lock.lock();

        try {
            Instant now = clock.instant();

            if (failures.size() >= MAX_CLIENTS && !failures.containsKey(client)) {
                pruneAll(now);
            }

            ArrayDeque<Instant> times = failures.computeIfAbsent(client, c -> new ArrayDeque<>());
            prune(times, now);
            times.addLast(now);
        } finally {
            lock.unlock();
        }
    }

    private void pruneAll(Instant now) {
        Iterator<Map.Entry<String, ArrayDeque<Instant>>> it = failures.entrySet().iterator();

        while (it.hasNext()) {
            ArrayDeque<Instant> times = it.next().getValue();
            prune(times, now);

            if (times.isEmpty()) {
                it.remove();
            }
        }
    }

    private void prune(ArrayDeque<Instant> times, Instant now) {
        Instant oldest = now.minus(window);

        while (!times.isEmpty() && !times.peekFirst().isAfter(oldest)) {
            times.removeFirst();
        }
    }
}
