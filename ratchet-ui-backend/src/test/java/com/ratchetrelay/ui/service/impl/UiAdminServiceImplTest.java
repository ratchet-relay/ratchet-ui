package com.ratchetrelay.ui.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestProperties;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.event.AdminProofChangedEvent;
import com.ratchetrelay.ui.event.CertificateChangedEvent;
import com.ratchetrelay.ui.event.ClusterChangedEvent;
import com.ratchetrelay.ui.repository.UserCertRepository;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** {@link UiAdminServiceImpl}: the proof time, the 30 s cache and its drops. */
public class UiAdminServiceImplTest {

    private final MovingClock clock = new MovingClock();
    private final List<Instant> asked = new ArrayList<>();
    private boolean open = true;
    private Instant proofAt = clock.instant();
    private Instant notAfter = clock.instant().plus(Duration.ofDays(30));

    @Test
    void aProofCountsForTheProofTime() {
        UiAdminServiceImpl admins = admins(new MockEnvironment());
        assertTrue(admins.isAdmin(1));
        clock.advance(Duration.ofHours(24));
        assertTrue(admins.isAdmin(1), "24 hours old still counts");
        clock.advance(Duration.ofSeconds(30));
        assertFalse(admins.isAdmin(1), "older than 24 hours");
        assertEquals(clock.instant().minus(Duration.ofHours(24)), asked.getLast());

        UiAdminServiceImpl longer =
                admins(new MockEnvironment().withProperty("ratchet.ui.admin.proof-hours", "48"));
        assertTrue(longer.isAdmin(1), "the setting");
    }

    @Test
    void anExpiredCertificateDoesNotCount() {
        UiAdminServiceImpl admins = admins(new MockEnvironment());
        notAfter = clock.instant();
        assertFalse(admins.isAdmin(1));
    }

    @Test
    void theCacheAndItsDrops() {
        UiAdminServiceImpl admins = admins(new MockEnvironment());
        assertTrue(admins.isAdmin(1));
        assertTrue(admins.isAdmin(2));
        assertEquals(2, asked.size());
        assertTrue(admins.isAdmin(1));
        assertEquals(2, asked.size(), "one query per user for 30 s");

        clock.advance(Duration.ofSeconds(31));
        admins.isAdmin(1);
        assertEquals(3, asked.size(), "asked again after 30 s");

        admins.certificateChanged(new CertificateChangedEvent(1, 7));
        assertEquals(1, admins.size(), "only that user");
        admins.isAdmin(1);
        admins.adminProofChanged(new AdminProofChangedEvent(1, 7, false));
        assertEquals(1, admins.size());
        admins.isAdmin(1);
        admins.clusterChanged(new ClusterChangedEvent(7, true));
        assertEquals(0, admins.size(), "every user");
    }

    @Test
    void nobodyBeforeTheDatabaseIsOpen() {
        open = false;
        assertFalse(admins(new MockEnvironment()).isAdmin(1));
        assertEquals(0, asked.size());
    }

    private UiAdminServiceImpl admins(MockEnvironment environment) {
        Database database =
                (Database)
                        Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {Database.class},
                                (proxy, method, args) -> {
                                    if (method.getName().equals("isOpen")) {
                                        return open;
                                    }

                                    throw new UnsupportedOperationException(method.getName());
                                });
        UserCertRepository certificates =
                (UserCertRepository)
                        Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {UserCertRepository.class},
                                (proxy, method, args) -> {
                                    if (!method.getName().equals("hasAdminProof")) {
                                        throw new UnsupportedOperationException(method.getName());
                                    }

                                    Instant since = (Instant) args[1];
                                    Instant now = (Instant) args[2];
                                    asked.add(since);
                                    return !proofAt.isBefore(since) && notAfter.isAfter(now);
                                });
        // The settings' database is closed, so they give the defaults or the presets.
        Database closed =
                (Database)
                        Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {Database.class},
                                (proxy, method, args) -> false);
        AccessSettingServiceImpl settings =
                new AccessSettingServiceImpl(TestProperties.of(environment), closed, null, null);
        return new UiAdminServiceImpl(database, certificates, settings, clock);
    }

    /** A clock the test moves. */
    private static final class MovingClock extends Clock {

        private Instant now = Instant.parse("2026-12-05T00:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
