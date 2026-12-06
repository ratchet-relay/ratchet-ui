package com.ratchetrelay.ui.crypto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestEnrollments;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The signatures of an enrollment, made the way WebCrypto makes them. */
class ChallengeSignaturesTest {

    private static final byte[] DATA =
            "ratchet-ui enrollment v1\nchallenge: x".getBytes(StandardCharsets.UTF_8);

    @Test
    void eachTypeTheBrowserSignsWith() {
        for (String algorithm : List.of("EC P-256", "EC P-384", "Ed25519", "RSA")) {
            KeyPair key = TestEnrollments.keyPair(algorithm);
            byte[] signature = decode(TestEnrollments.sign(key.getPrivate(), DATA));
            assertTrue(ChallengeSignatures.verify(key.getPublic(), DATA, signature), algorithm);
            assertFalse(
                    ChallengeSignatures.verify(key.getPublic(), "other".getBytes(), signature),
                    algorithm + ": over other bytes");
            assertFalse(
                    ChallengeSignatures.verify(
                            TestEnrollments.keyPair(algorithm).getPublic(), DATA, signature),
                    algorithm + ": another key");
        }
    }

    @Test
    void ecdsaIsRAndSNotDer() {
        KeyPair p256 = TestEnrollments.keyPair("EC P-256");
        byte[] p1363 = decode(TestEnrollments.sign(p256.getPrivate(), DATA));
        assertEquals(64, p1363.length, "r||s");
        byte[] der = decode(TestEnrollments.sign(p256.getPrivate(), DATA, "SHA256withECDSA"));
        assertFalse(ChallengeSignatures.verify(p256.getPublic(), DATA, der), "DER is refused");

        // P-384 is signed with SHA-384, as WebCrypto's ES384.
        KeyPair p384 = TestEnrollments.keyPair("EC P-384");
        byte[] sha256 =
                decode(
                        TestEnrollments.sign(
                                p384.getPrivate(), DATA, "SHA256withECDSAinP1363Format"));
        assertFalse(ChallengeSignatures.verify(p384.getPublic(), DATA, sha256));
    }

    @Test
    void garbageIsNoSignature() {
        KeyPair key = TestEnrollments.keyPair("EC P-256");
        assertFalse(ChallengeSignatures.verify(key.getPublic(), DATA, new byte[0]));
        assertFalse(ChallengeSignatures.verify(key.getPublic(), DATA, new byte[64]));
        assertEquals(List.of("ES256", "ES384", "EdDSA", "RS256"), ChallengeSignatures.ALGORITHMS);
    }

    private static byte[] decode(String s) {
        return Base64.getUrlDecoder().decode(s);
    }
}
