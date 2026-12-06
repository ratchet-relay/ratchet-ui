package com.ratchetrelay.ui.crypto;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.exception.CryptoException;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.time.Clock;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;
import org.junit.jupiter.api.Test;

/** The issuer key: made EC P-256, its CSR, and its seal under the master key. */
class IssuerKeysTest {

    private final SecureRandom random = new SecureRandom();

    @Test
    void theCsrIsSignedByTheKeyAndNamesTheCluster() {
        DatabaseIssuerKey key = DatabaseIssuerKey.generate(random);
        assertEquals(
                256,
                ((ECPublicKey) key.publicKey()).getParams().getCurve().getField().getFieldSize());
        String pem = new CertificateMinter(Clock.systemUTC(), new SecureRandom()).csr(key, "prod");
        assertTrue(pem.startsWith("-----BEGIN CERTIFICATE REQUEST-----\n"), pem);
        assertEquals(key.publicKey(), TestIssuerChains.csrKey(pem), "signed by the key");
        PKCS10CertificationRequest request = TestIssuerChains.parse(pem);
        assertEquals(
                "prod",
                request.getSubject().getRDNs(BCStyle.O)[0].getFirst().getValue().toString());
        assertEquals(
                CertificateMinter.SUBJECT_CN,
                request.getSubject().getRDNs(BCStyle.CN)[0].getFirst().getValue().toString());
        assertEquals(0, request.getAttributes().length, "nothing requested");
        assertEquals(64, key.publicKeySha256().length());

        String longName =
                new CertificateMinter(Clock.systemUTC(), new SecureRandom())
                        .csr(key, "n".repeat(100));
        assertEquals(
                64,
                TestIssuerChains.parse(longName)
                        .getSubject()
                        .getRDNs(BCStyle.O)[0]
                        .getFirst()
                        .getValue()
                        .toString()
                        .length());
    }

    @Test
    void theSealOpensOnlyInItsOwnRow() {
        MasterKeyring keyring = new MasterKeyring(random);
        keyring.use(MasterKey.generate(random));
        IssuerKeySeal seal = new IssuerKeySeal(keyring);
        DatabaseIssuerKey key = DatabaseIssuerKey.generate(random);
        String sealed = seal.seal(3, 9, key);
        assertFalse(sealed.contains("BEGIN"));

        DatabaseIssuerKey opened = seal.open(3, 9, sealed, key.publicKey());
        assertArrayEquals(key.privateKey().getEncoded(), opened.privateKey().getEncoded());
        assertThrows(CryptoException.class, () -> seal.open(3, 10, sealed, key.publicKey()));
        assertThrows(CryptoException.class, () -> seal.open(4, 9, sealed, key.publicKey()));
    }
}
