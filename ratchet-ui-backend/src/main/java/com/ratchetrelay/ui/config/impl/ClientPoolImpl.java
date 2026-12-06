package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.ui.config.ClientPool;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The {@link ClientPool} in a map. Every change to an entry runs inside the map's {@code compute}
 * for its key, so a use and a close of the same entry never cross; building and closing clients run
 * outside it.
 */
public final class ClientPoolImpl implements ClientPool {

    private static final Logger LOG = LoggerFactory.getLogger(ClientPoolImpl.class);

    private final Map<Key, Entry> entries = new ConcurrentHashMap<>();
    private final Clock clock;

    /**
     * @param clock the clock (idle times)
     */
    public ClientPoolImpl(Clock clock) {
        this.clock = clock;
    }

    @Override
    public <T> T use(
            String sessionId,
            long userId,
            long clusterId,
            Supplier<RatchetClient> build,
            Function<RatchetClient, T> work) {
        Key key = new Key(sessionId, clusterId);
        List<Entry> replaced = new ArrayList<>(1);
        Entry[] built = new Entry[1];
        Entry entry =
                entries.compute(
                        key,
                        (k, old) -> {
                            if (old != null && old.userId == userId) {
                                old.inUse++;
                                return old;
                            }

                            if (old != null) {
                                replaced.add(old);
                            }

                            Entry fresh = new Entry(userId, clock.instant());
                            fresh.inUse = 1;
                            built[0] = fresh;
                            return fresh;
                        });

        for (Entry old : replaced) {
            old.close();
        }

        try {
            RatchetClient client;

            if (built[0] != null) {
                try {
                    client = build.get();
                } catch (RuntimeException | Error e) {
                    entries.remove(key, entry);
                    entry.client.completeExceptionally(e);
                    throw e;
                }

                entry.client.complete(client);
            } else {
                client = await(entry);
            }

            return work.apply(client);
        } finally {
            Instant now = clock.instant();
            entries.computeIfPresent(
                    key,
                    (k, e) -> {
                        if (e == entry) {
                            e.inUse--;
                            e.lastUsed = now;
                        }

                        return e;
                    });
        }
    }

    @Override
    public void put(String sessionId, long userId, long clusterId, RatchetClient client) {
        Entry fresh = new Entry(userId, clock.instant());
        fresh.client.complete(client);
        Entry old = entries.put(new Key(sessionId, clusterId), fresh);

        if (old != null) {
            old.close();
        }
    }

    @Override
    public int closeSession(String sessionId) {
        return closeWhere((k, e) -> k.sessionId.equals(sessionId));
    }

    @Override
    public int closeUser(long userId, String keep) {
        return closeWhere((k, e) -> e.userId == userId && !k.sessionId.equals(keep));
    }

    @Override
    public int closeUserCluster(long userId, long clusterId) {
        return closeWhere((k, e) -> e.userId == userId && k.clusterId == clusterId);
    }

    @Override
    public int closeCluster(long clusterId) {
        return closeWhere((k, e) -> k.clusterId == clusterId);
    }

    @Override
    public int closeIdle(Duration idle) {
        Instant cut = clock.instant().minus(idle);
        List<Entry> closed = new ArrayList<>();

        for (Key k : new ArrayList<>(entries.keySet())) {
            entries.computeIfPresent(
                    k,
                    (key, e) -> {
                        if (e.inUse == 0 && e.client.isDone() && !e.lastUsed.isAfter(cut)) {
                            closed.add(e);
                            return null;
                        }

                        return e;
                    });
        }

        for (Entry e : closed) {
            e.close();
        }

        if (!closed.isEmpty()) {
            LOG.debug("Closed {} idle cluster clients", closed.size());
        }

        return closed.size();
    }

    @Override
    public void closeAll() {
        closeWhere((k, e) -> true);
    }

    @Override
    public int size() {
        return entries.size();
    }

    private int closeWhere(Matcher matcher) {
        List<Entry> closed = new ArrayList<>();

        for (Map.Entry<Key, Entry> e : new ArrayList<>(entries.entrySet())) {
            if (matcher.test(e.getKey(), e.getValue())
                    && entries.remove(e.getKey(), e.getValue())) {
                closed.add(e.getValue());
            }
        }

        for (Entry e : closed) {
            e.close();
        }

        return closed.size();
    }

    private static RatchetClient await(Entry entry) {
        try {
            return entry.client.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException r) {
                throw r;
            }

            if (e.getCause() instanceof Error err) {
                throw err;
            }

            throw e;
        }
    }

    @FunctionalInterface
    private interface Matcher {
        boolean test(Key key, Entry entry);
    }

    private static final class Key {

        private final String sessionId;
        private final long clusterId;

        private Key(String sessionId, long clusterId) {
            this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
            this.clusterId = clusterId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && k.clusterId == clusterId && k.sessionId.equals(sessionId);
        }

        @Override
        public int hashCode() {
            return sessionId.hashCode() * 31 + Long.hashCode(clusterId);
        }
    }

    private static final class Entry {

        private final long userId;
        private final CompletableFuture<RatchetClient> client = new CompletableFuture<>();

        /** Changed only inside the map's compute for the entry's key. */
        private int inUse;

        private volatile Instant lastUsed;

        private Entry(long userId, Instant now) {
            this.userId = userId;
            this.lastUsed = now;
        }

        /** Closes the client now, or once its build ends. */
        private void close() {
            client.whenComplete((c, failure) -> {
                if (c != null) {
                    try {
                        c.close();
                    } catch (RuntimeException e) {
                        LOG.debug(
                                "Closing a cluster client failed: {}",
                                e.getClass().getSimpleName());
                    }
                }
            });
        }
    }
}
