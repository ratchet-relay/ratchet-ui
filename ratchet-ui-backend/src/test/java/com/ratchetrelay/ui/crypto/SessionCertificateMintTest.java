package com.ratchetrelay.ui.crypto;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.model.certificate.ClientKey;
import com.ratchetrelay.ui.support.SpiffeIds;
import java.security.SecureRandom;
import java.security.cert.CertPathValidator;
import java.security.cert.CertificateFactory;
import java.security.cert.PKIXParameters;
import java.security.cert.TrustAnchor;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * {@link CertificateMinter#sessionCertificate} (u5.md section 3.2): the extensions, the SAN exactly
 * the SPIFFE ID, the dates, a positive 128-bit serial, and a chain that verifies under the
 * intermediate and its client CA.
 */
public class SessionCertificateMintTest {

    private static final String ID = "spiffe://example.org/user/ann";

    @Test
    void aSessionCertificateUnderTheIntermediate() throws Exception {
        TestIssuerChains.Ca ca = TestIssuerChains.clientCa("clients-ca", Duration.ofDays(400));
        DatabaseIssuerKey key = DatabaseIssuerKey.generate(new SecureRandom());
        X509Certificate intermediate =
                TestIssuerChains.intermediate(ca, key.publicKey()).domain("example.org").make();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        CertificateMinter minter =
                new CertificateMinter(Clock.fixed(now, ZoneOffset.UTC), new SecureRandom());
        Instant end = now.plus(Duration.ofMinutes(60));

        ClientKey made = minter.sessionCertificate(key, intermediate, ID, end);
        X509Certificate leaf = made.chain().get(0);
        assertEquals(List.of(leaf, intermediate), made.chain(), "the leaf, then the intermediate");
        assertEquals("EC", made.privateKey().getAlgorithm());
        assertEquals(256, ((ECPublicKey) leaf.getPublicKey()).getParams().getOrder().bitLength());
        assertEquals(ID, SpiffeIds.principal(leaf).orElseThrow());
        assertEquals(1, leaf.getSubjectAlternativeNames().size(), "the SPIFFE ID is its only name");
        assertEquals("CN=ann", leaf.getSubjectX500Principal().getName());
        assertEquals(intermediate.getSubjectX500Principal(), leaf.getIssuerX500Principal());
        assertEquals(-1, leaf.getBasicConstraints(), "not a CA");
        assertTrue(leaf.getCriticalExtensionOIDs().contains("2.5.29.19"), "CA:FALSE critical");
        assertTrue(leaf.getCriticalExtensionOIDs().contains("2.5.29.15"), "keyUsage critical");
        boolean[] usage = leaf.getKeyUsage();
        assertTrue(usage[0], "digitalSignature");

        for (int i = 1; i < usage.length; i++) {
            assertTrue(!usage[i], "only digitalSignature");
        }

        assertEquals(List.of("1.3.6.1.5.5.7.3.2"), leaf.getExtendedKeyUsage(), "clientAuth");
        assertTrue(leaf.getExtensionValue("2.5.29.14") != null, "subject key id");
        assertTrue(leaf.getExtensionValue("2.5.29.35") != null, "authority key id");
        assertEquals(Date.from(end), leaf.getNotAfter());
        assertEquals(Date.from(now.minus(CertificateMinter.CLOCK_SKEW)), leaf.getNotBefore());
        assertEquals(1, leaf.getSerialNumber().signum(), "positive");
        assertTrue(leaf.getSerialNumber().bitLength() <= 128);
        leaf.verify(intermediate.getPublicKey());

        // PKIX from the client CA, as a server checks it (the intermediate's constraint applies).
        PKIXParameters params = new PKIXParameters(Set.of(new TrustAnchor(ca.certificate(), null)));
        params.setRevocationEnabled(false);
        params.setDate(Date.from(now));
        CertPathValidator.getInstance("PKIX")
                .validate(
                        CertificateFactory.getInstance("X.509")
                                .generateCertPath(List.of(leaf, intermediate)),
                        params);

        ClientKey other = minter.sessionCertificate(key, intermediate, ID, end);
        assertNotEquals(leaf.getSerialNumber(), other.chain().get(0).getSerialNumber());
        assertNotEquals(leaf.getPublicKey(), other.chain().get(0).getPublicKey(), "a new key");
        assertThrows(
                IllegalArgumentException.class,
                () -> minter.sessionCertificate(key, intermediate, ID, now));
    }

    @Test
    void theKeyManagersHandOutTheirKey() {
        TestIssuerChains.Ca ca = TestIssuerChains.clientCa("clients-ca", Duration.ofDays(400));
        DatabaseIssuerKey key = DatabaseIssuerKey.generate(new SecureRandom());
        X509Certificate intermediate = TestIssuerChains.intermediate(ca, key.publicKey()).make();
        CertificateMinter minter = new CertificateMinter(Clock.systemUTC(), new SecureRandom());
        ClientKey made =
                minter.sessionCertificate(
                        key, intermediate, ID, Instant.now().plus(Duration.ofMinutes(5)));

        FixedKeyManager fixed = new FixedKeyManager(made);
        assertNull(fixed.chooseClientAlias(new String[] {"RSA"}, null, null), "not its type");
        String alias = fixed.chooseClientAlias(new String[] {"RSA", "EC"}, null, null);
        assertEquals("client", alias);
        assertArrayEquals(
                made.chain().toArray(new X509Certificate[0]), fixed.getCertificateChain(alias));
        assertEquals(made.privateKey(), fixed.getPrivateKey(alias));
        assertNull(fixed.getPrivateKey("other"));
        assertNull(fixed.chooseServerAlias("EC", null, null), "never a server");
    }
}
