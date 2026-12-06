package com.ratchetrelay.ui.crypto;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

/** Argon2id and its stored parameters. */
public class PassphraseKdfTest {

    @Test
    void parametersParseAndFormat() {
        KdfParameters p = KdfParameters.parse("m=65536,t=3,p=1");
        assertEquals(65536, p.memoryKib());
        assertEquals(3, p.iterations());
        assertEquals(1, p.parallelism());
        assertEquals("m=65536,t=3,p=1", p.format());
        assertEquals(p, KdfParameters.parse("t=3,p=1,m=65536"));
        assertEquals(p, KdfParameters.builder().build(), "the defaults");

        for (String bad :
                new String[] {
                    "",
                    "m=65536,t=3",
                    "m=65536,t=3,p=1,x=2",
                    "mem=1,t=1,p=1",
                    "m=x,t=1,p=1",
                    "m=512,t=1,p=1",
                    "m=1024,t=0,p=1",
                    "m=1024,t=11,p=1",
                    "m=1024,t=1,p=9"
                }) {
            assertThrows(IllegalArgumentException.class, () -> KdfParameters.parse(bad), bad);
        }
    }

    /** The same passphrase, salt and parameters give the same key; any change gives another. */
    @Test
    void argon2idIsDeterministicAndSalted() {
        KdfParameters small = KdfParameters.parse("m=1024,t=1,p=1");
        PassphraseKdf kdf = new Argon2idKdf(small);
        assertEquals(small, kdf.defaults());
        byte[] salt = HexFormat.of().parseHex("0102030405060708090a0b0c0d0e0f10");
        byte[] a = kdf.derive("a long passphrase".toCharArray(), salt, small);
        assertEquals(32, a.length);
        assertArrayEquals(a, kdf.derive("a long passphrase".toCharArray(), salt.clone(), small));
        assertFalse(Arrays.equals(a, kdf.derive("a long passphrasE".toCharArray(), salt, small)));
        byte[] otherSalt = salt.clone();
        otherSalt[0] = 9;
        assertFalse(
                Arrays.equals(a, kdf.derive("a long passphrase".toCharArray(), otherSalt, small)));
        assertFalse(
                Arrays.equals(
                        a,
                        kdf.derive(
                                "a long passphrase".toCharArray(),
                                salt,
                                KdfParameters.parse("m=1024,t=2,p=1"))),
                "the parameters count");
    }
}
