package com.ratchetrelay.ui.repository.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;

/** The user tables' rules, run against whichever database a test opened. */
public final class UserStorageChecks {

    private UserStorageChecks() {}

    static void run(UserRepository users) {
        Instant now = Instant.ofEpochMilli(1_700_000_000_000L);
        AppUser a = users.create("A", "a@x.org", true, UserState.ACTIVE, now);
        assertTrue(a.id() > 0);
        assertEquals("a@x.org", a.email().orElseThrow());
        assertTrue(a.emailVerified());
        assertEquals(now, a.createdAt());
        assertThrows(
                DuplicateKeyException.class,
                () -> users.create("A2", "a@x.org", true, UserState.PENDING, now),
                "one user per e-mail");
        assertThrows(
                DuplicateKeyException.class,
                () -> users.create("A3", "a@x.org", false, UserState.PENDING, now),
                "unverified addresses too");
        AppUser u1 = users.create("U1", "u1@x.org", false, UserState.PENDING, now);
        AppUser u2 = users.create("U2", null, false, UserState.PENDING, now);
        AppUser noMail = users.create("N", null, true, UserState.ACTIVE, now);
        assertTrue(u2.id() > u1.id(), "users without an address are many");
        assertFalse(u1.emailVerified());
        assertFalse(noMail.emailVerified(), "no e-mail is never verified");
        assertEquals(u1.id(), users.findByEmail("u1@x.org").orElseThrow().id());
        assertTrue(users.findByVerifiedEmail("u1@x.org").isEmpty());
        assertThrows(
                DuplicateKeyException.class,
                () -> users.updateProfile(u1.id(), "U1", "a@x.org", true));
        assertThrows(
                DuplicateKeyException.class,
                () -> users.updateProfile(u1.id(), "U1", "a@x.org", false));
        users.updateProfile(u1.id(), "U1 renamed", "b@x.org", true);
        assertEquals(u1.id(), users.findByVerifiedEmail("b@x.org").orElseThrow().id());
        assertEquals(a.id(), users.findByVerifiedEmail("a@x.org").orElseThrow().id());
        assertTrue(users.findByVerifiedEmail("c@x.org").isEmpty());
        assertTrue(users.findByEmail("u1@x.org").isEmpty(), "the old address is free");

        users.addLogin(a.id(), "corp", "https://idp.example.com", "sub-1", now);
        users.addLogin(a.id(), "github", "https://api.github.com", "42", now);
        assertThrows(
                DuplicateKeyException.class,
                () -> users.addLogin(u1.id(), "corp", "https://idp.example.com", "sub-1", now));
        users.addLogin(u1.id(), "other", "https://other.example.com", "sub-1", now);
        assertEquals(
                a.id(), users.findByLogin("https://idp.example.com", "sub-1").orElseThrow().id());
        assertEquals(
                u1.id(),
                users.findByLogin("https://other.example.com", "sub-1").orElseThrow().id());
        assertEquals(2, users.logins(a.id()).size());
        assertEquals("corp", users.logins(a.id()).get(0).method());
        users.loginUsed("https://api.github.com", "42", now.plusSeconds(60));
        assertEquals(now.plusSeconds(60), users.logins(a.id()).get(1).lastUsedAt().orElseThrow());

        users.addCredential(u2.id(), "user-two", "{bcrypt}$2a$10$x", now);
        assertThrows(
                DuplicateKeyException.class,
                () -> users.addCredential(noMail.id(), "user-two", "{noop}x", now));
        assertEquals("user-two", users.localUserName(u2.id()).orElseThrow());
        users.setPasswordHash(u2.id(), "{bcrypt}$2a$10$y", now);
        assertEquals(
                "{bcrypt}$2a$10$y", users.findCredential("user-two").orElseThrow().passwordHash());
        users.signedIn(u2.id(), now.plusSeconds(5));
        assertEquals(
                now.plusSeconds(5), users.find(u2.id()).orElseThrow().lastSignInAt().orElseThrow());
        assertTrue(users.any());

        // A password an admin sets must be changed; a rehash keeps that.
        assertFalse(users.mustChangePassword(u2.id()));
        assertTrue(users.setPassword(u2.id(), "{bcrypt}$2a$10$z", true, now));
        users.setPasswordHash(u2.id(), "{bcrypt}$2a$10$w", now);
        assertTrue(users.mustChangePassword(u2.id()));
        assertTrue(users.findCredential("user-two").orElseThrow().mustChange());
        assertTrue(users.setPassword(u2.id(), "{bcrypt}$2a$10$v", false, now));
        assertFalse(users.mustChangePassword(u2.id()));
        assertFalse(users.setPassword(a.id(), "{bcrypt}$2a$10$v", true, now), "no local account");
        assertFalse(users.mustChangePassword(a.id()));

        // Lists, pages and names.
        assertEquals(List.of(u1.id(), u2.id()), ids(users.list(UserState.PENDING, null, 10)));
        assertEquals(
                List.of(a.id(), u1.id(), u2.id(), noMail.id()), ids(users.list(null, null, 10)));
        assertEquals(List.of(u2.id()), ids(users.list(null, u1.id(), 1)));
        assertTrue(users.list(null, noMail.id(), 10).isEmpty());
        Map<Long, String> names = users.displayNames(List.of(a.id(), u1.id(), a.id(), 999_999L));
        assertEquals(Map.of(a.id(), "A", u1.id(), "U1 renamed"), names);
        assertTrue(users.displayNames(List.of()).isEmpty());

        // Approve, disable, enable: each only from the right state; the first approver stays.
        assertTrue(users.activate(u1.id(), UserState.PENDING, a.id(), now.plusSeconds(1)));
        assertFalse(users.activate(u1.id(), UserState.PENDING, a.id(), now.plusSeconds(1)));
        AppUser approved = users.find(u1.id()).orElseThrow();
        assertEquals(UserState.ACTIVE, approved.state());
        assertEquals(a.id(), approved.approvedBy().orElseThrow());
        assertEquals(now.plusSeconds(1), approved.approvedAt().orElseThrow());
        assertTrue(users.disable(u1.id()));
        assertFalse(users.disable(u1.id()));
        assertEquals(UserState.DISABLED, users.find(u1.id()).orElseThrow().state());
        assertTrue(users.activate(u1.id(), UserState.DISABLED, noMail.id(), now.plusSeconds(9)));
        assertEquals(a.id(), users.find(u1.id()).orElseThrow().approvedBy().orElseThrow());
        assertFalse(users.activate(999_999L, UserState.PENDING, a.id(), now));

        // Refusing deletes a pending user with its logins and local account (ON DELETE CASCADE).
        users.addLogin(u2.id(), "corp", "https://idp.example.com", "sub-u2", now);
        assertFalse(users.deletePending(a.id()), "active users are not refused");
        assertTrue(users.deletePending(u2.id()));
        assertFalse(users.deletePending(u2.id()));
        assertTrue(users.find(u2.id()).isEmpty());
        assertTrue(users.findCredential("user-two").isEmpty());
        assertTrue(users.findByLogin("https://idp.example.com", "sub-u2").isEmpty());
        assertTrue(users.localUserName(u2.id()).isEmpty());
    }

    private static List<Long> ids(List<AppUser> list) {
        return list.stream().map(AppUser::id).toList();
    }
}
