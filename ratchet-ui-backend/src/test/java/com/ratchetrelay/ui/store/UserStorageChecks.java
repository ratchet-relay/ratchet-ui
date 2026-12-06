package com.ratchetrelay.ui.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.user.AppUser;
import com.ratchetrelay.ui.user.UserState;
import java.time.Instant;
import org.springframework.dao.DuplicateKeyException;

/** The user tables' rules, run against whichever database a test opened. */
final class UserStorageChecks {

    private UserStorageChecks() {
    }

    static void run(UserRepository users) {
        Instant now = Instant.ofEpochMilli(1_700_000_000_000L);
        AppUser a = users.create("A", "a@x.org", true, UserState.ACTIVE, now);
        assertTrue(a.id() > 0);
        assertEquals("a@x.org", a.email().orElseThrow());
        assertTrue(a.emailVerified());
        assertEquals(now, a.createdAt());
        assertThrows(DuplicateKeyException.class, () -> users.create("A2", "a@x.org", true, UserState.PENDING, now),
            "one user per verified e-mail");
        AppUser u1 = users.create("U1", "a@x.org", false, UserState.PENDING, now);
        AppUser u2 = users.create("U2", "a@x.org", false, UserState.PENDING, now);
        assertTrue(u2.id() > u1.id(), "unverified copies are allowed");
        assertFalse(u1.emailVerified());
        AppUser noMail = users.create("N", null, true, UserState.ACTIVE, now);
        assertFalse(noMail.emailVerified(), "no e-mail is never verified");
        assertThrows(DuplicateKeyException.class, () -> users.updateProfile(u1.id(), "U1", "a@x.org", true));
        users.updateProfile(u1.id(), "U1 renamed", "b@x.org", true);
        assertEquals(u1.id(), users.findByVerifiedEmail("b@x.org").orElseThrow().id());
        assertEquals(a.id(), users.findByVerifiedEmail("a@x.org").orElseThrow().id());
        assertTrue(users.findByVerifiedEmail("c@x.org").isEmpty());

        users.addLogin(a.id(), "corp", "https://idp.example.com", "sub-1", now);
        users.addLogin(a.id(), "github", "https://api.github.com", "42", now);
        assertThrows(DuplicateKeyException.class,
            () -> users.addLogin(u1.id(), "corp", "https://idp.example.com", "sub-1", now));
        users.addLogin(u1.id(), "other", "https://other.example.com", "sub-1", now);
        assertEquals(a.id(), users.findByLogin("https://idp.example.com", "sub-1").orElseThrow().id());
        assertEquals(u1.id(), users.findByLogin("https://other.example.com", "sub-1").orElseThrow().id());
        assertEquals(2, users.logins(a.id()).size());
        assertEquals("corp", users.logins(a.id()).get(0).method());
        users.loginUsed("https://api.github.com", "42", now.plusSeconds(60));
        assertEquals(now.plusSeconds(60), users.logins(a.id()).get(1).lastUsedAt().orElseThrow());

        users.addCredential(u2.id(), "user-two", "{bcrypt}$2a$10$x", now);
        assertThrows(DuplicateKeyException.class, () -> users.addCredential(noMail.id(), "user-two", "{noop}x", now));
        assertEquals("user-two", users.localUserName(u2.id()).orElseThrow());
        users.setPasswordHash(u2.id(), "{bcrypt}$2a$10$y", now);
        assertEquals("{bcrypt}$2a$10$y", users.findCredential("user-two").orElseThrow().passwordHash());
        users.signedIn(u2.id(), now.plusSeconds(5));
        assertEquals(now.plusSeconds(5), users.find(u2.id()).orElseThrow().lastSignInAt().orElseThrow());
        assertTrue(users.any());
    }
}
