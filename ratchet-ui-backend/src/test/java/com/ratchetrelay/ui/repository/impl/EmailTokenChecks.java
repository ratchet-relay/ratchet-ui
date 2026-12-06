package com.ratchetrelay.ui.repository.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.EmailToken;
import com.ratchetrelay.ui.model.user.EmailTokenPurpose;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.EmailTokenRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import java.time.Instant;

/**
 * The {@code email_token} table and the session version, run against whichever database a test
 * opened.
 */
public final class EmailTokenChecks {

    private EmailTokenChecks() {}

    static void run(UserRepository users, EmailTokenRepository tokens) {
        Instant now = Instant.ofEpochMilli(1_800_000_000_000L);
        AppUser u = users.create("T", "t@x.org", true, UserState.ACTIVE, now);
        users.addCredential(u.id(), "token-user", "{noop}x", now);
        assertEquals(0, u.sessionVersion());
        assertEquals(1, users.bumpSessionVersion(u.id()));
        assertEquals(1, users.find(u.id()).orElseThrow().sessionVersion());

        tokens.replace(
                u.id(),
                EmailTokenPurpose.RESET,
                "a".repeat(64),
                "t@x.org",
                now,
                now.plusSeconds(60));
        tokens.replace(
                u.id(),
                EmailTokenPurpose.CONFIRM,
                "c".repeat(64),
                "new@x.org",
                now,
                now.plusSeconds(60));
        EmailToken reset = tokens.find("a".repeat(64), EmailTokenPurpose.RESET, now).orElseThrow();
        assertEquals(u.id(), reset.userId());
        assertEquals("t@x.org", reset.email());
        assertTrue(
                tokens.find("a".repeat(64), EmailTokenPurpose.CONFIRM, now).isEmpty(),
                "another purpose");
        assertTrue(
                tokens.find("a".repeat(64), EmailTokenPurpose.RESET, now.plusSeconds(60)).isEmpty(),
                "expired");

        // A new link replaces the old one of the same purpose only.
        tokens.replace(
                u.id(),
                EmailTokenPurpose.RESET,
                "b".repeat(64),
                "t@x.org",
                now,
                now.plusSeconds(60));
        assertTrue(tokens.find("a".repeat(64), EmailTokenPurpose.RESET, now).isEmpty());
        assertEquals(
                "new@x.org",
                tokens.latest(u.id(), EmailTokenPurpose.CONFIRM, now).orElseThrow().email());

        // Single use.
        EmailToken b = tokens.find("b".repeat(64), EmailTokenPurpose.RESET, now).orElseThrow();
        assertTrue(tokens.delete(b.id()));
        assertFalse(tokens.delete(b.id()));

        // A new password ends reset links, not confirmation links.
        tokens.replace(
                u.id(),
                EmailTokenPurpose.RESET,
                "d".repeat(64),
                "t@x.org",
                now,
                now.plusSeconds(60));
        assertTrue(users.setPassword(u.id(), "{noop}y", false, now));
        assertTrue(tokens.find("d".repeat(64), EmailTokenPurpose.RESET, now).isEmpty());
        assertTrue(tokens.latest(u.id(), EmailTokenPurpose.CONFIRM, now).isPresent());

        // The daily clean-up, and the cascade with the user.
        assertEquals(1, tokens.deleteExpired(now.plusSeconds(61)));
        tokens.replace(
                u.id(),
                EmailTokenPurpose.CONFIRM,
                "e".repeat(64),
                "new@x.org",
                now,
                now.plusSeconds(60));
        users.disable(u.id());
        assertEquals(0, tokens.deleteExpired(now));
    }
}
