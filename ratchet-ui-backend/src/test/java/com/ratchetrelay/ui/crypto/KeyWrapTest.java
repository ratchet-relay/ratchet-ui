package com.ratchetrelay.ui.crypto;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ratchetrelay.ui.exception.CryptoException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

/** The B unlock's key wrapping. */
public class KeyWrapTest {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat HEX = HexFormat.of();

    /** RFC 5869, test case 3: SHA-256, no salt, no info. */
    @Test
    void hkdfMatchesTheRfc() {
        byte[] ikm = new byte[22];
        Arrays.fill(ikm, (byte) 0x0b);
        assertEquals(
                "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8",
                HEX.formatHex(KeyWrap.hkdf(ikm, new byte[0], 42)));
    }

    /** RFC 5869, test case 1: with a salt and info. */
    @Test
    void hkdfWithSaltMatchesTheRfc() {
        byte[] ikm = new byte[22];
        Arrays.fill(ikm, (byte) 0x0b);
        assertEquals(
                "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
                HEX.formatHex(
                        KeyWrap.hkdf(
                                HEX.parseHex("000102030405060708090a0b0c"),
                                ikm,
                                HEX.parseHex("f0f1f2f3f4f5f6f7f8f9"),
                                42)));
    }

    @Test
    void aPrfOutputGivesOneUnlockKey() {
        byte[] prf = new byte[32];
        RANDOM.nextBytes(prf);
        byte[] key = KeyWrap.passkeyUnlockKey(prf);
        assertEquals(32, key.length);
        assertArrayEquals(key, KeyWrap.passkeyUnlockKey(prf.clone()));
        assertFalse(Arrays.equals(prf, key), "derived, not the output itself");
        assertThrows(CryptoException.class, () -> KeyWrap.passkeyUnlockKey(new byte[16]));
        assertThrows(CryptoException.class, () -> KeyWrap.passkeyUnlockKey(null));
    }

    @Test
    void aWrappedKeyOpensOnlyWithItsKeyAndPlace() {
        byte[] dataKey = KeyWrap.newDataKey(RANDOM);
        byte[] unlockKey = KeyWrap.newDataKey(RANDOM);
        byte[] wrapped = KeyWrap.wrap(unlockKey, dataKey, "data-key|user:1|passphrase", RANDOM);
        assertEquals(12 + 32 + 16, wrapped.length);
        assertArrayEquals(
                dataKey, KeyWrap.unwrap(unlockKey, wrapped, "data-key|user:1|passphrase"));
        assertFalse(
                Arrays.equals(
                        wrapped,
                        KeyWrap.wrap(unlockKey, dataKey, "data-key|user:1|passphrase", RANDOM)),
                "a new nonce each time");

        CryptoException wrongKey =
                assertThrows(
                        CryptoException.class,
                        () ->
                                KeyWrap.unwrap(
                                        KeyWrap.newDataKey(RANDOM),
                                        wrapped,
                                        "data-key|user:1|passphrase"));
        assertEquals("the wrapped value does not open with this key", wrongKey.getMessage());
        assertThrows(
                CryptoException.class,
                () -> KeyWrap.unwrap(unlockKey, wrapped, "data-key|user:2|passphrase"));
        byte[] changed = wrapped.clone();
        changed[20] ^= 1;
        assertThrows(
                CryptoException.class,
                () -> KeyWrap.unwrap(unlockKey, changed, "data-key|user:1|passphrase"));
        assertThrows(CryptoException.class, () -> KeyWrap.unwrap(unlockKey, new byte[10], "x"));
        assertThrows(CryptoException.class, () -> KeyWrap.wrap(new byte[16], dataKey, "x", RANDOM));
    }

    @Test
    void wipeZeroes() {
        byte[] secret = {1, 2, 3};
        KeyWrap.wipe(secret);
        assertArrayEquals(new byte[3], secret);
        KeyWrap.wipe(null);
    }
}
