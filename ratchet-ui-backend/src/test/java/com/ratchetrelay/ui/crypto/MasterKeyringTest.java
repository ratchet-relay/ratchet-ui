package com.ratchetrelay.ui.crypto;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.exception.CryptoException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import org.junit.jupiter.api.Test;

public class MasterKeyringTest {

    private static final byte[] SECRET = "client secret".getBytes(StandardCharsets.UTF_8);

    private final SecureRandom random = new SecureRandom();
    private final MasterKey key = MasterKey.generate(random);
    private final MasterKeyring keyring = ring(key);

    @Test
    void sealsAndOpens() {
        byte[] sealed = keyring.seal(SECRET, "auth_provider.client_secret:3");
        assertEquals(1 + 8 + 12 + SECRET.length + 16, sealed.length);
        assertEquals(1, sealed[0]);
        assertArrayEquals(SECRET, keyring.open(sealed, "auth_provider.client_secret:3"));
    }

    @Test
    void eachSealUsesANewNonce() {
        assertFalse(Arrays.equals(keyring.seal(SECRET, "c"), keyring.seal(SECRET, "c")));
    }

    @Test
    void anotherContextDoesNotOpen() {
        byte[] sealed = keyring.seal(SECRET, "auth_provider.client_secret:3");
        assertThrows(
                CryptoException.class, () -> keyring.open(sealed, "auth_provider.client_secret:4"));
    }

    @Test
    void anotherKeyNamesBothKeys() {
        byte[] sealed = keyring.seal(SECRET, "c");
        MasterKey other = MasterKey.generate(random);
        CryptoException e =
                assertThrows(CryptoException.class, () -> ring(other).open(sealed, "c"));
        assertTrue(
                e.getMessage().contains(key.id()) && e.getMessage().contains(other.id()),
                e.getMessage());
    }

    @Test
    void anyChangedByteFails() {
        byte[] sealed = keyring.seal(SECRET, "c");

        for (int i = 1 + 8; i < sealed.length; i++) {
            byte[] changed = sealed.clone();
            changed[i] ^= 1;
            assertThrows(CryptoException.class, () -> keyring.open(changed, "c"), "byte " + i);
        }
    }

    @Test
    void unknownVersionAndShortValuesFail() {
        byte[] sealed = keyring.seal(SECRET, "c");
        sealed[0] = 2;
        assertThrows(CryptoException.class, () -> keyring.open(sealed, "c"));
        assertThrows(CryptoException.class, () -> keyring.open(new byte[36], "c"));
    }

    @Test
    void noKeyNoSealing() {
        MasterKeyring empty = new MasterKeyring(random);
        assertFalse(empty.isReady());
        assertThrows(IllegalStateException.class, () -> empty.seal(SECRET, "c"));
    }

    @Test
    void keyIdAndText() {
        assertTrue(key.id().matches("[0-9a-f]{16}"), key.id());
        assertEquals("MasterKey{id=" + key.id() + "}", key.toString());
        assertEquals(key.id(), MasterKey.fromBase64(key.toBase64()).id());
    }

    @Test
    void badKeyTextNeverShowsInTheMessage() {
        String notBase64 = "secret!!value";
        CryptoException e =
                assertThrows(CryptoException.class, () -> MasterKey.fromBase64(notBase64));
        assertFalse(e.getMessage().contains(notBase64));
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        e = assertThrows(CryptoException.class, () -> MasterKey.fromBase64(shortKey));
        assertFalse(e.getMessage().contains(shortKey));
    }

    private MasterKeyring ring(MasterKey k) {
        MasterKeyring ring = new MasterKeyring(random);
        ring.use(k);
        return ring;
    }
}
