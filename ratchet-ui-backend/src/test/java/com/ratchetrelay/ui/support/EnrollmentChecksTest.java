package com.ratchetrelay.ui.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestEnrollments;
import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.crypto.CertificateMinter;
import com.ratchetrelay.ui.crypto.DatabaseIssuerKey;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.CertificateInfo;
import com.ratchetrelay.ui.model.certificate.ClientKey;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** The checks of an enrolled certificate, each refusal. */
class EnrollmentChecksTest {

    private static final String ANN = "spiffe://example.org/user/ann";

    private final TestIssuerChains.Ca ca =
            TestIssuerChains.clientCa("clients-ca", Duration.ofDays(400));
    private final DatabaseIssuerKey issuerKey = DatabaseIssuerKey.generate(new SecureRandom());
    private final X509Certificate intermediate =
            TestIssuerChains.intermediate(ca, issuerKey.publicKey()).domain("example.org").make();
    private final List<X509Certificate> above = List.of(ca.certificate());

    @Test
    void aUsersCertificateUnderTheClientCaIsTaken() {
        for (String algorithm : List.of("EC P-256", "EC P-384", "Ed25519", "RSA")) {
            TestEnrollments.Leaf leaf = TestEnrollments.leaf(ca, ANN).algorithm(algorithm).make();
            List<X509Certificate> chain = EnrollmentChecks.parse(leaf.pem());
            EnrollmentChecks.trust(chain, intermediate, above, Instant.now());
            String spiffeId =
                    EnrollmentChecks.principal(chain.get(0), "example.org", "example.org");
            assertEquals(ANN, spiffeId);
            EnrollmentChecks.dates(chain.get(0), Instant.now());
            CertificateInfo info = EnrollmentChecks.info(chain, spiffeId);
            assertTrue(
                    info.keyAlgorithm().startsWith(algorithm.split(" ")[0]), info.keyAlgorithm());
            assertEquals(1, info.chainLength());
        }

        // Through a CA between the leaf and the client CA, given in the chain.
        TestEnrollments.Leaf team =
                TestEnrollments.leaf(ca, "spiffe://example.org/team").asCa().make();
        TestIssuerChains.Ca teamCa = new TestIssuerChains.Ca(team.key(), team.chain().get(0));
        TestEnrollments.Leaf under =
                TestEnrollments.leaf(teamCa, ANN).withChain(team.chain().get(0)).make();
        EnrollmentChecks.trust(
                EnrollmentChecks.parse(under.pem()), intermediate, above, Instant.now());
        // The client CA itself may be in the chain too.
        EnrollmentChecks.trust(
                EnrollmentChecks.parse(
                        TestEnrollments.leaf(ca, ANN).withChain(ca.certificate()).make().pem()),
                intermediate,
                above,
                Instant.now());
    }

    @Test
    void theChain() {
        refused(
                RefusedException.Reason.INVALID,
                "never leaves your browser",
                () ->
                        EnrollmentChecks.parse(
                                "-----BEGIN PRIVATE KEY-----\nAAAA\n-----END PRIVATE KEY-----\n"));
        refused(
                RefusedException.Reason.CERTIFICATE_INVALID,
                "no PEM certificate",
                () -> EnrollmentChecks.parse("nothing"));
        refused(
                RefusedException.Reason.CERTIFICATE_INVALID,
                "only CERTIFICATE blocks",
                () ->
                        EnrollmentChecks.parse(
                                TestEnrollments.leaf(ca, ANN).make().pem()
                                        + "-----BEGIN CERTIFICATE REQUEST-----\nAAAA\n"
                                        + "-----END CERTIFICATE REQUEST-----\n"));
        X509Certificate c = ca.certificate();
        refused(
                RefusedException.Reason.CERTIFICATE_INVALID,
                "at most 4",
                () -> EnrollmentChecks.parse(TestIssuerChains.pem(c, c, c, c, c)));
    }

    @Test
    void theTrust() {
        TestIssuerChains.Ca stranger = TestIssuerChains.clientCa("stranger", Duration.ofDays(10));
        untrusted("not under this cluster's client CA", TestEnrollments.leaf(stranger, ANN).make());
        untrusted(
                "clientAuth",
                TestEnrollments.leaf(ca, ANN).eku(KeyPurposeId.id_kp_serverAuth).make());

        // A session certificate of this UI's own issuer cannot enroll, with or without the
        // intermediate in its chain.
        ClientKey session =
                new CertificateMinter(Clock.systemUTC(), new SecureRandom())
                        .sessionCertificate(
                                issuerKey,
                                intermediate,
                                ANN,
                                Instant.now().plus(Duration.ofHours(1)));

        for (List<X509Certificate> chain :
                List.of(session.chain(), session.chain().subList(0, 1))) {
            RefusedException e =
                    assertThrows(
                            RefusedException.class,
                            () ->
                                    EnrollmentChecks.trust(
                                            chain, intermediate, above, Instant.now()));
            assertEquals(RefusedException.Reason.UNTRUSTED_CERTIFICATE, e.reason());
            assertTrue(e.getMessage().contains("this UI's own issuer"), e.getMessage());
        }

        // An expired leaf is not refused as untrusted: the dates say so after.
        TestEnrollments.Leaf old =
                TestEnrollments.leaf(ca, ANN)
                        .dates(
                                Instant.now().minus(Duration.ofDays(3)),
                                Instant.now().minus(Duration.ofDays(1)))
                        .make();
        EnrollmentChecks.trust(old.chain(), intermediate, above, Instant.now());
        refused(
                RefusedException.Reason.EXPIRED,
                "expired",
                () -> EnrollmentChecks.dates(old.chain().get(0), Instant.now()));
        TestEnrollments.Leaf later =
                TestEnrollments.leaf(ca, ANN)
                        .dates(
                                Instant.now().plus(Duration.ofDays(1)),
                                Instant.now().plus(Duration.ofDays(3)))
                        .make();
        EnrollmentChecks.trust(later.chain(), intermediate, above, Instant.now());
        refused(
                RefusedException.Reason.NOT_YET_VALID,
                "valid from",
                () -> EnrollmentChecks.dates(later.chain().get(0), Instant.now()));
    }

    @Test
    void thePrincipal() {
        refused(
                RefusedException.Reason.NO_SPIFFE_ID,
                "no SPIFFE ID",
                () ->
                        EnrollmentChecks.principal(
                                TestEnrollments.leaf(ca, null).make().chain().get(0),
                                "example.org",
                                null));
        refused(
                RefusedException.Reason.NO_SPIFFE_ID,
                "not under /node/",
                () ->
                        EnrollmentChecks.principal(
                                TestEnrollments.leaf(ca, "spiffe://example.org/node/n1")
                                        .make()
                                        .chain()
                                        .get(0),
                                "example.org",
                                null));
        X509Certificate other =
                TestEnrollments.leaf(ca, "spiffe://other.org/user/ann").make().chain().get(0);
        refused(
                RefusedException.Reason.OUTSIDE_TRUST_DOMAIN,
                "is not this cluster's (example.org)",
                () -> EnrollmentChecks.principal(other, "example.org", null));
        refused(
                RefusedException.Reason.OUTSIDE_TRUST_DOMAIN,
                "name constraint (example.net)",
                () -> EnrollmentChecks.principal(other, "other.org", "example.net"));
        assertEquals(
                "spiffe://other.org/user/ann",
                EnrollmentChecks.principal(other, "other.org", "example.net,other.org"));
        assertEquals(
                "spiffe://a.other.org/u",
                EnrollmentChecks.principal(
                        TestEnrollments.leaf(ca, "spiffe://a.other.org/u").make().chain().get(0),
                        "a.other.org",
                        ".other.org"));
    }

    private void untrusted(String expected, TestEnrollments.Leaf leaf) {
        refused(
                RefusedException.Reason.UNTRUSTED_CERTIFICATE,
                expected,
                () -> EnrollmentChecks.trust(leaf.chain(), intermediate, above, Instant.now()));
    }

    private static void refused(RefusedException.Reason reason, String expected, Executable check) {
        RefusedException e = assertThrows(RefusedException.class, check);
        assertEquals(reason, e.reason(), e.getMessage());
        assertTrue(e.getMessage().contains(expected), e.getMessage());
        assertFalse(e.getMessage().contains("MII"), "never quotes a certificate");
    }
}
