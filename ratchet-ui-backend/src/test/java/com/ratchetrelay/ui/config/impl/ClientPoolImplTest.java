package com.ratchetrelay.ui.config.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ratchetrelay.client.RatchetClient;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * The client pool, with fake clients: builds, idle close, and the closes that follow sessions and
 * changes.
 */
public class ClientPoolImplTest {

    private final MutableClock clock = new MutableClock();
    private final ClientPoolImpl pool = new ClientPoolImpl(clock);
    private final AtomicInteger builds = new AtomicInteger();
    private final AtomicInteger closes = new AtomicInteger();

    @Test
    void oneBuildForConcurrentCallers() throws Exception {
        CountDownLatch building = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Supplier<RatchetClient> slow =
                () -> {
                    building.countDown();
                    await(release);
                    return client();
                };
        ExecutorService threads = Executors.newFixedThreadPool(4);

        try {
            List<Future<RatchetClient>> results = new ArrayList<>();

            for (int i = 0; i < 4; i++) {
                results.add(threads.submit(() -> pool.use("s1", 7, 1, slow, c -> c)));
            }

            building.await(5, TimeUnit.SECONDS);
            Thread.sleep(50);
            release.countDown();
            RatchetClient first = results.get(0).get(5, TimeUnit.SECONDS);

            for (Future<RatchetClient> f : results) {
                assertSame(first, f.get(5, TimeUnit.SECONDS));
            }
        } finally {
            threads.shutdownNow();
        }

        assertEquals(1, builds.get());
        assertEquals(1, pool.size());
    }

    @Test
    void aFailedBuildLeavesNothing() {
        assertThrows(
                IllegalStateException.class,
                () ->
                        pool.use(
                                "s1",
                                7,
                                1,
                                () -> {
                                    throw new IllegalStateException("cannot connect");
                                },
                                c -> c));
        assertEquals(0, pool.size());
        pool.use("s1", 7, 1, this::client, c -> c);
        assertEquals(1, pool.size());
    }

    @Test
    void idleClose() {
        pool.use("s1", 7, 1, this::client, c -> c);
        clock.advance(Duration.ofMinutes(4));
        pool.use("s2", 7, 1, this::client, c -> c);
        assertEquals(0, pool.closeIdle(Duration.ofMinutes(5)));
        clock.advance(Duration.ofMinutes(2));
        assertEquals(1, pool.closeIdle(Duration.ofMinutes(5)), "s1 unused for 6 minutes");
        assertEquals(1, closes.get());
        pool.use("s1", 7, 1, this::client, c -> c);
        assertEquals(3, builds.get(), "rebuilt on the next use");
    }

    @Test
    void notClosedWhileInUse() {
        pool.use(
                "s1",
                7,
                1,
                this::client,
                c -> {
                    clock.advance(Duration.ofMinutes(10));
                    assertEquals(0, pool.closeIdle(Duration.ofMinutes(5)));
                    return c;
                });
        assertEquals(0, pool.closeIdle(Duration.ofMinutes(5)), "just used");
    }

    @Test
    void closesFollowSessionsUsersCertificatesAndClusters() {
        pool.use("s1", 7, 1, this::client, c -> c);
        pool.use("s1", 7, 2, this::client, c -> c);
        pool.use("s2", 7, 1, this::client, c -> c);
        pool.use("s3", 8, 1, this::client, c -> c);
        assertEquals(4, pool.size());
        assertEquals(1, pool.closeUserCluster(7, 2));
        assertEquals(1, pool.closeUser(7, "s2"), "s1's client of cluster 1; s2 kept");
        assertEquals(2, pool.closeCluster(1));
        assertEquals(0, pool.size());
        assertEquals(4, closes.get());
        pool.use("s4", 9, 3, this::client, c -> c);
        assertEquals(1, pool.closeSession("s4"));
    }

    @Test
    void putReplacesAndAnotherUserRebuilds() {
        RatchetClient a = client();
        pool.put("s1", 7, 1, a);
        assertSame(a, pool.use("s1", 7, 1, this::client, c -> c));
        pool.put("s1", 7, 1, client());
        assertEquals(1, closes.get(), "the replaced one");
        pool.use("s1", 8, 1, this::client, c -> c);
        assertEquals(2, closes.get(), "a session id of another user never shares");
        pool.closeAll();
        assertEquals(0, pool.size());
    }

    private RatchetClient client() {
        builds.incrementAndGet();
        return (RatchetClient)
                Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[] {RatchetClient.class},
                        (proxy, method, args) -> {
                            if (method.getName().equals("close")) {
                                closes.incrementAndGet();
                                return null;
                            }

                            if (method.getName().equals("hashCode")) {
                                return System.identityHashCode(proxy);
                            }

                            if (method.getName().equals("equals")) {
                                return proxy == args[0];
                            }

                            return null;
                        });
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class MutableClock extends Clock {

        private Instant now = Instant.parse("2026-12-05T10:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
