package com.ratchetrelay.ui.support;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

public class FailureLimiterTest {

    private final MovingClock clock = new MovingClock();
    private final FailureLimiter limiter = new FailureLimiter(clock, 5, Duration.ofMinutes(1));

    @Test
    void fiveFailuresInAMinuteStopAClient() {
        for (int i = 0; i < 4; i++) {
            limiter.failed("a");
            assertTrue(limiter.allowed("a"));
        }

        limiter.failed("a");
        assertFalse(limiter.allowed("a"));
        assertTrue(limiter.allowed("b"));
    }

    @Test
    void failuresAgeOutOfTheWindow() {
        for (int i = 0; i < 5; i++) {
            limiter.failed("a");
            clock.advance(Duration.ofSeconds(10));
        }

        assertFalse(limiter.allowed("a"));
        clock.advance(Duration.ofSeconds(11));
        assertTrue(limiter.allowed("a"));
    }

    /** A clock the test moves. */
    static final class MovingClock extends Clock {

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
