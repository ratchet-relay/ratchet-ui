package com.ratchetrelay.ui.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.crypto.IssuerKey;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.cluster.ClusterState;
import com.ratchetrelay.ui.model.issuer.CheckedIssuerChain;
import java.security.KeyPair;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.junit.jupiter.api.Test;

/** The checks of an issuer's signed chain, each refusal, and the operator's command. */
class IssuerChainsTest {

    private static final Duration BANNER = Duration.ofDays(30);

    private final TestIssuerChains.Ca ca =
            TestIssuerChains.clientCa("clients-ca", Duration.ofDays(400));
    private final KeyPair key = TestIssuerChains.keyPair();
    private final String hash = IssuerKey.publicKeySha256(key.getPublic());

    @Test
    void theToolsChainIsTaken() {
        X509Certificate intermediate =
                TestIssuerChains.intermediate(ca, key.getPublic())
                        .domain("example.org")
                        .dates(
                                Instant.now().minusSeconds(60),
                                Instant.now().plus(Duration.ofDays(90)))
                        .make();
        CheckedIssuerChain c =
                IssuerChains.check(
                        TestIssuerChains.pem(intermediate, ca.certificate()),
                        hash,
                        Instant.now(),
                        BANNER);
        assertEquals(intermediate, c.intermediate());
        assertEquals(ca.certificate(), c.anchor());
        assertEquals("example.org", c.nameConstraint().orElseThrow());
        assertTrue(c.warnings().isEmpty(), c.warnings().toString());
        assertEquals(1, Pem.certificates(c.certificatePem(), "t").size());
        assertEquals(List.of(ca.certificate()), Pem.certificates(c.chainPem(), "t"));
        assertEquals(64, c.fingerprint().length());
    }

    @Test
    void noConstraintAndANearEndAreWarned() {
        CheckedIssuerChain c =
                IssuerChains.check(
                        TestIssuerChains.intermediate(ca, key.getPublic())
                                .dates(
                                        Instant.now().minusSeconds(60),
                                        Instant.now().plus(Duration.ofDays(10)))
                                .chain(),
                        hash,
                        Instant.now(),
                        BANNER);
        assertTrue(c.nameConstraint().isEmpty());
        assertEquals(2, c.warnings().size(), c.warnings().toString());
        assertTrue(c.warnings().contains(IssuerChains.NO_CONSTRAINT));
        assertTrue(c.warnings().get(0).contains("ends in 9 days"), c.warnings().get(0));
    }

    /** Owner, U5b-2: a client CA with pathlen:0 cannot have an intermediate with usable leaves. */
    @Test
    void aClientCaWithoutRoomForTheIntermediateIsRefused() {
        TestIssuerChains.Ca zero = TestIssuerChains.clientCa("zero", Duration.ofDays(400), 0);
        refused(
                "the client CA allows no intermediate below it (pathlen:0)",
                TestIssuerChains.intermediate(zero, key.getPublic()).chain());

        TestIssuerChains.Ca one = TestIssuerChains.clientCa("one", Duration.ofDays(400), 1);
        assertEquals(
                one.certificate(),
                IssuerChains.check(
                                TestIssuerChains.intermediate(one, key.getPublic()).chain(),
                                hash,
                                Instant.now(),
                                BANNER)
                        .anchor());

        // A root above a client CA must leave room for both CAs below it.
        TestIssuerChains.Ca root = TestIssuerChains.clientCa("root", Duration.ofDays(500), 1);
        KeyPair middleKey = TestIssuerChains.keyPair();
        X509Certificate middle =
                TestIssuerChains.intermediate(root, middleKey.getPublic())
                        .pathLength(1)
                        .eku(null)
                        .make();
        TestIssuerChains.Ca middleCa = new TestIssuerChains.Ca(middleKey, middle);
        refused(
                "certificate 3 allows only 1 CA below it (pathlen:1)",
                TestIssuerChains.pem(
                        TestIssuerChains.intermediate(middleCa, key.getPublic()).make(),
                        middle,
                        root.certificate()));
    }

    @Test
    void eachRefusal() {
        String good = TestIssuerChains.intermediate(ca, key.getPublic()).chain();
        refused(
                "one certificate only",
                TestIssuerChains.pem(TestIssuerChains.intermediate(ca, key.getPublic()).make()));
        refused("no PEM certificate", "nothing here");
        refused(
                "only CERTIFICATE blocks",
                good + "-----BEGIN PRIVATE KEY-----\nAAAA\n-----END PRIVATE KEY-----\n");
        refused(
                "at most 4",
                good + TestIssuerChains.pem(ca.certificate(), ca.certificate(), ca.certificate()));

        RefusedException other =
                assertThrows(
                        RefusedException.class,
                        () ->
                                IssuerChains.check(
                                        TestIssuerChains.intermediate(
                                                        ca, TestIssuerChains.keyPair().getPublic())
                                                .chain(),
                                        hash,
                                        Instant.now(),
                                        BANNER));
        assertEquals(RefusedException.Reason.ISSUER_KEY_MISMATCH, other.reason());

        refused("is not a CA", TestIssuerChains.intermediate(ca, key.getPublic()).notCa().chain());
        refused(
                "pathlen:0",
                TestIssuerChains.intermediate(ca, key.getPublic()).pathLength(null).chain());
        refused(
                "pathlen:0",
                TestIssuerChains.intermediate(ca, key.getPublic()).pathLength(1).chain());
        refused(
                "keyCertSign",
                TestIssuerChains.intermediate(ca, key.getPublic()).noKeyCertSign().chain());
        refused(
                "clientAuth",
                TestIssuerChains.intermediate(ca, key.getPublic())
                        .eku(KeyPurposeId.id_kp_serverAuth)
                        .chain());
        refused(
                "not signed by certificate 2",
                TestIssuerChains.intermediate(ca, key.getPublic())
                        .signedBy(TestIssuerChains.keyPair())
                        .chain());
        TestIssuerChains.Ca stranger = TestIssuerChains.clientCa("stranger", Duration.ofDays(400));
        refused(
                "not issued by certificate 2",
                TestIssuerChains.pem(
                        TestIssuerChains.intermediate(ca, key.getPublic()).make(),
                        stranger.certificate()));
        refused(
                "certificate 2 is not a CA",
                TestIssuerChains.pem(
                        TestIssuerChains.intermediate(ca, key.getPublic()).make(),
                        TestIssuerChains.intermediate(ca, TestIssuerChains.keyPair().getPublic())
                                .notCa()
                                .make()));
        refused(
                "has expired",
                TestIssuerChains.intermediate(ca, key.getPublic())
                        .dates(
                                Instant.now().minus(Duration.ofDays(3)),
                                Instant.now().minus(Duration.ofDays(1)))
                        .chain());
        refused(
                "not valid yet",
                TestIssuerChains.intermediate(ca, key.getPublic())
                        .dates(
                                Instant.now().plus(Duration.ofHours(1)),
                                Instant.now().plus(Duration.ofDays(3)))
                        .chain());
        refused(
                "ends after the CA",
                TestIssuerChains.intermediate(ca, key.getPublic())
                        .dates(
                                Instant.now().minusSeconds(60),
                                Instant.now().plus(Duration.ofDays(500)))
                        .chain());
    }

    @Test
    void aStartWithinTheSkewIsTaken() {
        IssuerChains.check(
                TestIssuerChains.intermediate(ca, key.getPublic())
                        .dates(
                                Instant.now().plus(Duration.ofMinutes(4)),
                                Instant.now().plus(Duration.ofDays(3)))
                        .chain(),
                hash,
                Instant.now(),
                BANNER);
    }

    @Test
    void theCommandAndFiles() {
        Cluster prod = cluster("Prod EU / main", "spiffe://example.org/node/*");
        assertEquals("ratchet-ui-prod-eu-main", IssuerChains.fileBase(prod));
        assertEquals(
                "rr_certgen intermediate --csr=ratchet-ui-prod-eu-main.csr"
                        + " --name=ratchet-ui-prod-eu-main --domain=example.org",
                IssuerChains.command(prod));
        assertTrue(IssuerChains.notice(prod).contains("trust domain example.org"));

        String other = "spiffe://other.example/node/*";
        assertEquals(64, IssuerChains.fileBase(cluster("x".repeat(100), other)).length());
        assertEquals("ratchet-ui-cluster-7", IssuerChains.fileBase(cluster("???", other)));
    }

    private void refused(String expected, String pem) {
        RefusedException e =
                assertThrows(
                        RefusedException.class,
                        () -> IssuerChains.check(pem, hash, Instant.now(), BANNER));
        assertEquals(RefusedException.Reason.ISSUER_INVALID, e.reason(), e.getMessage());
        assertTrue(e.getMessage().contains(expected), e.getMessage());
        assertFalse(e.getMessage().contains("MII"), "never quotes a block's content");
    }

    private static Cluster cluster(String name, String identity) {
        return Cluster.builder()
                .id(7)
                .name(name)
                .mode(ClusterMode.ISSUED)
                .state(ClusterState.PENDING)
                .nodes(List.of("localhost:7443"))
                .serverCa("ca")
                .serverIdentity(identity)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
    }
}
