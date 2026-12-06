package com.ratchetrelay.ui.repository.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.crypto.KdfParameters;
import com.ratchetrelay.ui.model.unlock.Passkey;
import com.ratchetrelay.ui.model.unlock.PasskeyState;
import com.ratchetrelay.ui.model.unlock.UnlockPassphrase;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import java.time.Instant;
import java.util.Set;

/**
 * The {@code passkey} and {@code unlock_passphrase} tables, run against whichever database a test
 * opened.
 */
public final class UnlockStorageChecks {

    private UnlockStorageChecks() {}

    static void run(UserRepository users, UnlockMethodRepository methods) {
        Instant now = Instant.ofEpochMilli(1_800_000_000_000L);
        AppUser u = users.create("U", null, false, UserState.ACTIVE, now);
        AppUser other = users.create("O", null, false, UserState.ACTIVE, now);
        boolean before = methods.anyUnlockMethod();

        assertTrue(methods.passkeyHandle(u.id()).isEmpty());
        methods.setPasskeyHandle(u.id(), "handle-u");
        assertEquals("handle-u", methods.passkeyHandle(u.id()).orElseThrow());
        assertEquals(u.id(), methods.userByPasskeyHandle("handle-u").orElseThrow());
        assertThrows(
                RuntimeException.class,
                () -> methods.setPasskeyHandle(other.id(), "handle-u"),
                "unique");

        String longId = "c".repeat(1366);
        Passkey p =
                methods.addPasskey(
                        Passkey.builder(u.id(), longId, "pk")
                                .signCount(3)
                                .uvInitialized(true)
                                .backupEligible(true)
                                .transports(Set.of("usb", "nfc"))
                                .attestationObject("att")
                                .clientData("cd")
                                .label("laptop")
                                .state(PasskeyState.PENDING)
                                .createdAt(now)
                                .build());
        assertTrue(p.id() > 0);
        Passkey read = methods.passkeyByCredential(longId).orElseThrow();
        assertEquals(PasskeyState.PENDING, read.state());
        assertEquals(Set.of("usb", "nfc"), read.transports());
        assertEquals(3, read.signCount());
        assertFalse(read.unlocks());
        assertFalse(methods.hasUnlockMethod(u.id()), "a pending passkey does not count");
        assertThrows(
                RuntimeException.class,
                () ->
                        methods.addPasskey(
                                Passkey.builder(other.id(), longId, "pk")
                                        .label("dup")
                                        .state(PasskeyState.PENDING)
                                        .createdAt(now)
                                        .build()),
                "a credential is enrolled once");

        assertTrue(methods.makeReady(p.id(), "sealed"));
        assertFalse(methods.makeReady(p.id(), "again"), "once");
        Passkey ready = methods.passkey(p.id()).orElseThrow();
        assertTrue(ready.unlocks());
        assertEquals("sealed", ready.wrappedKey().orElseThrow());
        assertTrue(methods.hasUnlockMethod(u.id()));
        assertTrue(methods.anyUnlockMethod());

        methods.passkeyUsed(longId, 9, now.plusSeconds(5));
        Passkey used = methods.passkey(p.id()).orElseThrow();
        assertEquals(9, used.signCount());
        assertEquals(now.plusSeconds(5), used.lastUsedAt().orElseThrow());

        // Pending ones older than the cut-off go; ready ones stay.
        methods.addPasskey(
                Passkey.builder(u.id(), "old", "pk")
                        .label("old")
                        .state(PasskeyState.PENDING)
                        .createdAt(now.minusSeconds(100))
                        .build());
        assertEquals(1, methods.deletePendingBefore(now));
        assertEquals(1, methods.passkeys(u.id()).size());

        assertFalse(methods.deletePasskey(p.id(), other.id()), "only its own user's");
        assertTrue(methods.deletePasskey(p.id(), u.id()));
        assertFalse(methods.hasUnlockMethod(u.id()));

        UnlockPassphrase first =
                new UnlockPassphrase(
                        u.id(),
                        KdfParameters.parse("m=1024,t=1,p=1"),
                        "salt1",
                        "wrapped1",
                        now,
                        now);
        methods.savePassphrase(first);
        assertTrue(methods.hasUnlockMethod(u.id()));
        methods.savePassphrase(
                new UnlockPassphrase(
                        u.id(),
                        KdfParameters.parse("m=2048,t=2,p=1"),
                        "salt2",
                        "wrapped2",
                        now,
                        now.plusSeconds(1)));
        UnlockPassphrase second = methods.passphrase(u.id()).orElseThrow();
        assertEquals("salt2", second.salt());
        assertEquals("m=2048,t=2,p=1", second.parameters().format());
        assertEquals(now.plusSeconds(1), second.updatedAt());
        assertTrue(methods.deletePassphrase(u.id()));
        assertFalse(methods.deletePassphrase(u.id()));
        assertEquals(before, methods.anyUnlockMethod());
    }
}
