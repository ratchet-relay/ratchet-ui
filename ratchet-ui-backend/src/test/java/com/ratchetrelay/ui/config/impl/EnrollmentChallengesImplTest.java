package com.ratchetrelay.ui.config.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.model.certificate.EnrollmentChallenge;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Enrollment challenges: the text, 5 minutes, used once, 3 per session, the drops. */
class EnrollmentChallengesImplTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00.123Z");

    private final MovingClock clock = new MovingClock();
    private final EnrollmentChallengesImpl challenges =
            new EnrollmentChallengesImpl(clock, new SecureRandom());

    @Test
    void theTextAndOneUse() {
        EnrollmentChallenge c = challenges.issue("s1", 12, 3, "https://ui.example.org");
        List<String> lines = List.of(new String(c.bytes(), StandardCharsets.UTF_8).split("\n"));
        assertEquals(7, lines.size(), lines.toString());
        assertEquals("ratchet-ui enrollment v1", lines.get(0));
        assertEquals("origin: https://ui.example.org", lines.get(1));
        assertEquals("user: 12", lines.get(2));
        assertEquals("cluster: 3", lines.get(3));
        assertEquals("challenge: " + c.id(), lines.get(4));
        assertTrue(lines.get(5).matches("nonce: [A-Za-z0-9_-]{43}"), lines.get(5));
        assertEquals("issued: 2026-12-06T10:00:00Z", lines.get(6));
        assertEquals(NOW.plus(Duration.ofMinutes(5)), c.expiresAt());
        assertNotEquals(c.id(), challenges.issue("s1", 12, 3, "o").id());

        assertTrue(challenges.take("s2", c.id()).isEmpty(), "another session's");
        assertEquals(c.id(), challenges.take("s1", c.id()).orElseThrow().id());
        assertTrue(challenges.take("s1", c.id()).isEmpty(), "used once");
    }

    @Test
    void fiveMinutes() {
        EnrollmentChallenge c = challenges.issue("s1", 1, 1, "o");
        clock.now = NOW.plus(Duration.ofMinutes(5)).minusMillis(1);
        EnrollmentChallenge d = challenges.issue("s1", 1, 1, "o");
        assertTrue(challenges.take("s1", c.id()).isPresent(), "just in time");
        clock.now = clock.now.plus(Duration.ofMinutes(5));
        assertTrue(challenges.take("s1", d.id()).isEmpty(), "expired");
        assertEquals(0, challenges.size(), "and gone");
    }

    @Test
    void aFourthDropsTheOldest() {
        EnrollmentChallenge first = challenges.issue("s1", 1, 1, "o");
        EnrollmentChallenge second = challenges.issue("s1", 1, 1, "o");
        challenges.issue("s1", 1, 1, "o");
        challenges.issue("s1", 1, 1, "o");
        challenges.issue("s2", 1, 1, "o");
        assertEquals(4, challenges.size());
        assertTrue(challenges.take("s1", first.id()).isEmpty(), "the oldest went");
        assertTrue(challenges.take("s1", second.id()).isPresent());
    }

    @Test
    void theDrops() {
        challenges.issue("s1", 1, 1, "o");
        challenges.issue("s2", 1, 1, "o");
        challenges.issue("s3", 1, 1, "o");
        challenges.issue("s4", 2, 1, "o");
        challenges.drop("s1");
        assertEquals(3, challenges.size());
        challenges.dropUser(1, "s2");
        assertEquals(2, challenges.size(), "s2 kept, s3 gone, the other user's kept");
        challenges.dropUser(2, null);
        assertEquals(1, challenges.size());
    }

    /** A clock the test moves. */
    private static final class MovingClock extends Clock {

        private Instant now = NOW;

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
