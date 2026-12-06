package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.reason;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.rule;
import static com.ratchetrelay.ui.controller.IssuerApiTest.chain;
import static com.ratchetrelay.ui.controller.IssuerApiTest.count;
import static com.ratchetrelay.ui.controller.IssuerApiTest.exec;
import static com.ratchetrelay.ui.controller.IssuerApiTest.find;
import static com.ratchetrelay.ui.controller.IssuerApiTest.waitingKey;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.exception.TlsException;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.FakeCluster;
import com.ratchetrelay.ui.FakeClusterSource;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.TestEnrollments;
import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.EnrollmentChallenges;
import com.ratchetrelay.ui.config.SessionCertificates;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.certificate.SessionCertificate;
import com.ratchetrelay.ui.service.EnrollmentService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * Enrollment and activation through the whole app (u5.md sections 3.1 and 4.1, U5b-2): the
 * challenge and its rules, the enrollment format and each refusal, {@code identity-in-use} on D,
 * the activation of a pending cluster by its creator (or any UI admin once the creator is gone),
 * the check call's session certificate and client kept, replace and delete, and audit rows that
 * hold no signature, challenge or key.
 */
public class EnrollmentApiTest {

    private static final String ANN = "spiffe://example.org/user/ann";
    private static final String BOB = "spiffe://example.org/user/bob";
    private static final TestIssuerChains.Ca CLIENT_CA =
            TestIssuerChains.clientCa("clients-ca", Duration.ofDays(400));

    @TempDir Path temp;

    @Test
    void enrollActivatesAndKeepsTheCheck() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            FakeCluster fake = ui.bean(FakeCluster.class);
            fake.acls(1, List.of(rule(ANN, "*", "admin")));
            fake.groups(List.of());
            long id = pendingWithIssuer(ui, "prod");
            String path = "/api/clusters/" + id + "/certificate";

            // The challenge: the text, for this user and cluster.
            JsonNode challenge = TestEnrollments.challenge(ui.browser(), id);
            String text = new String(TestEnrollments.bytes(challenge), StandardCharsets.UTF_8);
            assertTrue(text.startsWith("ratchet-ui enrollment v1\norigin: " + ui.baseUrl()), text);
            assertTrue(text.contains("\nuser: " + root + "\ncluster: " + id + "\n"), text);
            assertTrue(
                    text.contains("\nchallenge: " + challenge.get("challengeId").asString()), text);
            assertEquals(4, challenge.get("algorithms").size());
            assertTrue(challenge.has("expiresAt"));

            // The creator enrolls, proven admin on *: stored, and the cluster is active.
            TestEnrollments.Leaf ann = TestEnrollments.leaf(CLIENT_CA, ANN).make();
            String signature =
                    TestEnrollments.sign(ann.key().getPrivate(), TestEnrollments.bytes(challenge));
            JsonNode enrolled =
                    expect(
                                    201,
                                    ui.put(
                                            path,
                                            TestEnrollments.body(
                                                    challenge.get("challengeId").asString(),
                                                    ann.pem(),
                                                    signature)))
                            .json();
            assertTrue(enrolled.get("certificate").get("enrolled").asBoolean());
            assertEquals(ANN, enrolled.get("certificate").get("spiffeId").asString());
            assertTrue(enrolled.get("certificate").get("adminAll").asBoolean());
            assertTrue(enrolled.get("me").get("admin").asBoolean());
            assertEquals(
                    "active",
                    expect(200, ui.get("/api/clusters/" + id)).json().get("state").asString());
            assertEquals(
                    0,
                    count(
                            ui,
                            "SELECT COUNT(*) FROM user_cert WHERE private_key IS NOT NULL"
                                    + " AND cluster_id = "
                                    + id),
                    "no key stored");
            AuditEvent enroll = only(ui, "certificate.enroll", AuditOutcome.OK);
            assertEquals(ANN, enroll.principal().orElseThrow());
            assertEquals("true", enroll.details().get("admin-all"));
            AuditEvent activate = only(ui, "cluster.activate", AuditOutcome.OK);
            assertEquals(ANN, activate.details().get("spiffe-id"));

            // The check's certificate and client are the session's: no second connect or row.
            assertEquals(1, fake.connects());
            assertEquals(1, find(ui, "certificate.session-issued").size());
            String session = ui.browser().cookie("JSESSIONID");
            SessionCertificate kept =
                    ui.bean(SessionCertificates.class).find(session, id).orElseThrow();
            expect(200, ui.get("/api/clusters/" + id + "/groups"));
            assertEquals(1, fake.connects(), "the check's client is pooled");
            assertEquals(kept.certificate(), fake.presented().get(0));
            assertEquals(1, find(ui, "certificate.session-issued").size());

            // The challenge was used up.
            reason(
                    400,
                    "challenge-invalid",
                    ui.put(
                            path,
                            TestEnrollments.body(
                                    challenge.get("challengeId").asString(),
                                    ann.pem(),
                                    signature)));

            // Enroll again with a new certificate: 200, a replace; the old client and session
            // certificate go, the check's become the session's.
            TestEnrollments.Leaf again = TestEnrollments.leaf(CLIENT_CA, ANN).make();
            JsonNode replaced = expect(200, TestEnrollments.enroll(ui.browser(), id, again)).json();
            assertNotEquals(
                    enrolled.get("certificate").get("fingerprintSha256").asString(),
                    replaced.get("certificate").get("fingerprintSha256").asString());
            only(ui, "certificate.replace", AuditOutcome.OK);
            assertEquals(2, fake.connects());
            assertNotEquals(
                    kept.serial(),
                    ui.bean(SessionCertificates.class).find(session, id).orElseThrow().serial());
            expect(200, ui.get("/api/clusters/" + id + "/groups"));
            assertEquals(2, fake.connects());
            assertEquals(1, find(ui, "cluster.activate").size(), "activated once");

            // No secret in the audit log.
            String audit = auditText(ui);
            assertFalse(audit.contains(signature), "no signature");
            assertFalse(audit.contains(challenge.get("challenge").asString()), "no challenge");
            assertFalse(audit.contains("PRIVATE KEY"));
            assertFalse(audit.contains("MII"), "no certificate or key");

            // Delete, as B.
            expect(204, ui.delete(path));
            assertTrue(
                    reason(409, "no-certificate", ui.get("/api/clusters/" + id + "/groups"))
                            .get("enroll")
                            .asBoolean());
        }
    }

    /**
     * The work given to run at activation shares the storing transaction (wizard step 10 finishes
     * setup there): when it throws, nothing is stored, the cluster stays pending, and the check's
     * certificate and client are dropped.
     */
    @Test
    void workAtActivationSharesItsTransaction() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            FakeCluster fake = ui.bean(FakeCluster.class);
            fake.acls(1, List.of(rule(ANN, "*", "admin")));
            long id = pendingWithIssuer(ui, "prod");
            JsonNode challenge = TestEnrollments.challenge(ui.browser(), id);
            TestEnrollments.Leaf ann = TestEnrollments.leaf(CLIENT_CA, ANN).make();
            CertificateUpload upload =
                    CertificateUpload.enrollment(
                            challenge.get("challengeId").asString(),
                            ann.pem(),
                            TestEnrollments.sign(
                                    ann.key().getPrivate(), TestEnrollments.bytes(challenge)));
            String session = ui.browser().cookie("JSESSIONID");
            List<Long> seen = new ArrayList<>();

            IllegalStateException thrown =
                    Assertions.assertThrows(
                            IllegalStateException.class,
                            () ->
                                    ui.bean(EnrollmentService.class)
                                            .enroll(
                                                    root,
                                                    session,
                                                    id,
                                                    upload,
                                                    activated -> {
                                                        seen.add(activated.id());
                                                        assertEquals(
                                                                "active", activated.state().id());
                                                        throw new IllegalStateException("no");
                                                    }));
            assertEquals("no", thrown.getMessage());
            assertEquals(List.of(id), seen);
            assertEquals(
                    "pending",
                    expect(200, ui.get("/api/clusters/" + id)).json().get("state").asString());
            assertEquals(0, count(ui, "SELECT COUNT(*) FROM user_cert WHERE cluster_id = " + id));
            assertTrue(find(ui, "certificate.enroll").isEmpty(), "rolled back");
            assertTrue(find(ui, "cluster.activate").isEmpty(), "rolled back");
            assertTrue(find(ui, "certificate.session-issued").isEmpty());
            assertEquals(0, ui.bean(SessionCertificates.class).size());

            // Without the work, the next enrollment activates it.
            expect(201, TestEnrollments.enroll(ui.browser(), id, ann));
            assertEquals(
                    "active",
                    expect(200, ui.get("/api/clusters/" + id)).json().get("state").asString());
        }
    }

    @Test
    void activationNeedsAdminOnAll() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            FakeCluster fake = ui.bean(FakeCluster.class);
            fake.acls(1, List.of(rule(ANN, "*", "monitor")));
            long id = pendingWithIssuer(ui, "prod");

            JsonNode refused =
                    reason(
                            403,
                            "not-admin",
                            TestEnrollments.enroll(
                                    ui.browser(), id, TestEnrollments.leaf(CLIENT_CA, ANN).make()));
            assertTrue(
                    refused.get("detail").asString().contains("rr_acl create-principal"),
                    refused.toString());
            assertEquals(
                    "pending",
                    expect(200, ui.get("/api/clusters/" + id)).json().get("state").asString());
            assertEquals(0, count(ui, "SELECT COUNT(*) FROM user_cert WHERE cluster_id = " + id));
            AuditEvent denied = only(ui, "cluster.activate", AuditOutcome.DENIED);
            assertEquals("not-admin", denied.details().get("reason"));
            assertEquals("true", denied.details().get("rights-known"));
            assertEquals(0, ui.bean(SessionCertificates.class).size(), "the check's is dropped");
            assertTrue(find(ui, "certificate.session-issued").isEmpty());
        }
    }

    @Test
    void whoEnrollsOnAPendingCluster() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            ui.bean(FakeCluster.class).acls(1, List.of(rule(BOB, "*", "admin")));
            long id = pendingWithIssuer(ui, "prod");
            String challenge = "/api/clusters/" + id + "/certificate/challenge";
            RunningUi.Browser bob = ClusterFixture.user(ui, "bob");
            long bobId = ClusterFixture.id(bob);

            // Not a UI admin: the pending cluster is not there.
            reason(404, "not-found", bob.post(challenge, ""));
            // A UI admin who did not add it: pending.
            ui.admins().grant(bobId);
            reason(409, "cluster-pending", bob.post(challenge, ""));

            // Once its creator is gone, any UI admin enrolls and activates it.
            exec(ui, "UPDATE cluster SET created_by = NULL WHERE id = " + id);
            expect(
                    201,
                    TestEnrollments.enroll(bob, id, TestEnrollments.leaf(CLIENT_CA, BOB).make()));
            assertEquals(
                    "active",
                    expect(200, bob.get("/api/clusters/" + id)).json().get("state").asString());
        }
    }

    @Test
    void theChallengeRules() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            ui.bean(FakeCluster.class).acls(1, List.of(rule(ANN, "*", "admin")));
            long id = pendingWithIssuer(ui, "prod");
            long other = pendingWithIssuer(ui, "other");
            TestEnrollments.Leaf ann = TestEnrollments.leaf(CLIENT_CA, ANN).make();
            String path = "/api/clusters/" + id + "/certificate";

            // A B cluster takes no enrollment.
            long uploaded =
                    ClusterReadApiTest.clusterWithCertificate(
                            ui, root, "b", Instant.now().plusSeconds(3600));
            reason(
                    400,
                    "invalid",
                    ui.post("/api/clusters/" + uploaded + "/certificate/challenge", ""));

            // Another cluster's challenge.
            JsonNode forOther = TestEnrollments.challenge(ui.browser(), other);
            reason(400, "challenge-invalid", put(ui.browser(), path, forOther, ann));

            // Another session's (the same user signed in elsewhere).
            RunningUi.Browser elsewhere = ClusterFixture.signIn(ui, "root");
            JsonNode theirs = TestEnrollments.challenge(elsewhere, id);
            reason(400, "challenge-invalid", put(ui.browser(), path, theirs, ann));

            // A fourth drops the oldest.
            List<JsonNode> four = new ArrayList<>();

            for (int i = 0; i < 4; i++) {
                four.add(TestEnrollments.challenge(ui.browser(), id));
            }

            reason(400, "challenge-invalid", put(ui.browser(), path, four.get(0), ann));
            expect(201, put(ui.browser(), path, four.get(1), ann));

            // Locked: 423, and the lock forgets the session's challenges.
            JsonNode open = TestEnrollments.challenge(ui.browser(), other);
            int before = ui.bean(EnrollmentChallenges.class).size();
            expect(204, ui.post("/api/session/lock", ""));
            assertTrue(ui.bean(EnrollmentChallenges.class).size() < before);
            expect(423, ui.post("/api/clusters/" + other + "/certificate/challenge", ""));
            expect(423, put(ui.browser(), "/api/clusters/" + other + "/certificate", open, ann));
        }
    }

    @Test
    void eachRefusal() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            FakeCluster fake = ui.bean(FakeCluster.class);
            fake.acls(1, List.of(rule(ANN, "*", "admin"), rule(BOB, "*", "monitor")));
            long id = pendingWithIssuer(ui, "prod");
            String path = "/api/clusters/" + id + "/certificate";
            TestEnrollments.Leaf ann = TestEnrollments.leaf(CLIENT_CA, ANN).make();
            expect(201, TestEnrollments.enroll(ui.browser(), id, ann));
            RunningUi.Browser bob = ClusterFixture.user(ui, "bob");

            // The wrong format for the mode, both ways.
            TestCertificates.Made b = TestCertificates.ec(BOB).make();
            JsonNode pem =
                    reason(
                            400,
                            "invalid",
                            bob.put(path, ClusterFixture.pemBody(b.certificatePem(), b.keyPem())));
            assertTrue(pem.get("detail").asString().contains("enroll"), pem.toString());
            long uploaded =
                    ClusterReadApiTest.clusterWithCertificate(
                            ui, root, "b", Instant.now().plusSeconds(3600));
            JsonNode onB =
                    reason(
                            400,
                            "invalid",
                            ui.put(
                                    "/api/clusters/" + uploaded + "/certificate",
                                    TestEnrollments.body("x", ann.pem(), "AAAA")));
            assertTrue(onB.get("detail").asString().contains("upload"), onB.toString());

            // A private key anywhere in the body.
            JsonNode key =
                    reason(
                            400,
                            "invalid",
                            bob.put(
                                    path,
                                    TestEnrollments.body("x", ann.pem() + b.keyPem(), "AAAA")));
            assertTrue(key.get("detail").asString().contains("never leaves your browser"));

            TestEnrollments.Leaf bobLeaf = TestEnrollments.leaf(CLIENT_CA, BOB).make();

            // A signature over other bytes, a DER signature, a signature that is not base64url.
            JsonNode c = TestEnrollments.challenge(bob, id);
            expectReason(
                    bob,
                    path,
                    c,
                    bobLeaf.pem(),
                    TestEnrollments.sign(bobLeaf.key().getPrivate(), "other".getBytes()),
                    400,
                    "signature-invalid");
            c = TestEnrollments.challenge(bob, id);
            expectReason(
                    bob,
                    path,
                    c,
                    bobLeaf.pem(),
                    TestEnrollments.sign(
                            bobLeaf.key().getPrivate(),
                            TestEnrollments.bytes(c),
                            "SHA256withECDSA"),
                    400,
                    "signature-invalid");
            c = TestEnrollments.challenge(bob, id);
            expectReason(bob, path, c, bobLeaf.pem(), "*not base64*", 400, "signature-invalid");

            // Signed by another key than the certificate's.
            c = TestEnrollments.challenge(bob, id);
            expectReason(
                    bob,
                    path,
                    c,
                    bobLeaf.pem(),
                    TestEnrollments.sign(ann.key().getPrivate(), TestEnrollments.bytes(c)),
                    400,
                    "signature-invalid");

            // Not under the cluster's client CA.
            refused(
                    bob,
                    id,
                    TestEnrollments.leaf(
                                    TestIssuerChains.clientCa("stranger", Duration.ofDays(10)), BOB)
                            .make(),
                    400,
                    "untrusted-certificate");
            // A session certificate of this UI cannot enroll.
            SessionCertificate session =
                    ui.bean(SessionCertificates.class)
                            .find(ui.browser().cookie("JSESSIONID"), id)
                            .orElseThrow();
            reason(
                    400,
                    "untrusted-certificate",
                    TestEnrollments.enroll(
                            bob,
                            id,
                            TestIssuerChains.pem(session.chain().toArray(new X509Certificate[0])),
                            session.privateKey()));
            // Outside the trust domain, no SPIFFE ID, a node ID.
            refused(
                    bob,
                    id,
                    TestEnrollments.leaf(CLIENT_CA, "spiffe://other.org/user/bob").make(),
                    400,
                    "outside-trust-domain");
            refused(bob, id, TestEnrollments.leaf(CLIENT_CA, null).make(), 400, "no-spiffe-id");
            refused(
                    bob,
                    id,
                    TestEnrollments.leaf(CLIENT_CA, "spiffe://example.org/node/n1").make(),
                    400,
                    "no-spiffe-id");
            // Dates.
            refused(
                    bob,
                    id,
                    TestEnrollments.leaf(CLIENT_CA, BOB)
                            .dates(
                                    Instant.now().minus(Duration.ofDays(3)),
                                    Instant.now().minus(Duration.ofDays(1)))
                            .make(),
                    400,
                    "expired");
            refused(
                    bob,
                    id,
                    TestEnrollments.leaf(CLIENT_CA, BOB)
                            .dates(
                                    Instant.now().plus(Duration.ofDays(1)),
                                    Instant.now().plus(Duration.ofDays(3)))
                            .make(),
                    400,
                    "not-yet-valid");

            // Another UI user's identity: refused, the other named in the audit only.
            int connects = fake.connects();
            JsonNode inUse =
                    refused(
                            bob,
                            id,
                            TestEnrollments.leaf(CLIENT_CA, ANN).make(),
                            409,
                            "identity-in-use");
            assertFalse(inUse.toString().contains("root"));
            assertEquals(connects, fake.connects(), "refused before connecting");
            AuditEvent row =
                    find(ui, "certificate.enroll").stream()
                            .filter(e -> "identity-in-use".equals(e.details().get("reason")))
                            .findFirst()
                            .orElseThrow();
            assertEquals(Long.toString(root), row.details().get("other-user"));

            // The cluster does not trust the issuer: 422, saying so.
            fake.fail("connect", new TlsException("handshake refused"));
            JsonNode tls = refused(bob, id, bobLeaf, 422, "tls-refused");
            assertTrue(tls.get("detail").asString().contains("does not trust this issuer"));

            // Every refusal of bob's is audited, none stored.
            assertEquals(
                    0,
                    count(
                            ui,
                            "SELECT COUNT(*) FROM user_cert WHERE user_id = "
                                    + ClusterFixture.id(bob)));
            assertTrue(
                    find(ui, "certificate.enroll").stream()
                                    .filter(e -> e.outcome() == AuditOutcome.FAILED)
                                    .count()
                            >= 12);

            // And at last bob enrolls.
            expect(201, TestEnrollments.enroll(bob, id, bobLeaf));
            assertFalse(auditText(ui).contains("MII"));
        }
    }

    private RunningUi start() {
        return RunningUi.start(temp.resolve("data"), Map.of(), FakeClusterSource.class);
    }

    /** A pending cluster of the default browser with its chain signed under the client CA. */
    static long pendingWithIssuer(RunningUi ui, String name) {
        long id = IssuerApiTest.pending(ui, name);
        X509Certificate intermediate =
                TestIssuerChains.intermediate(CLIENT_CA, waitingKey(ui, id))
                        .domain("example.org")
                        .make();
        expect(
                200,
                ui.put(
                        "/api/clusters/" + id + "/issuer",
                        chain(TestIssuerChains.pem(intermediate, CLIENT_CA.certificate()))));
        return id;
    }

    private static RunningUi.Reply put(
            RunningUi.Browser b, String path, JsonNode challenge, TestEnrollments.Leaf leaf) {
        return b.put(
                path,
                TestEnrollments.body(
                        challenge.get("challengeId").asString(),
                        leaf.pem(),
                        TestEnrollments.sign(
                                leaf.key().getPrivate(), TestEnrollments.bytes(challenge))));
    }

    private static JsonNode refused(
            RunningUi.Browser b, long id, TestEnrollments.Leaf leaf, int status, String reason) {
        return reason(status, reason, TestEnrollments.enroll(b, id, leaf));
    }

    private static void expectReason(
            RunningUi.Browser b,
            String path,
            JsonNode challenge,
            String pem,
            String signature,
            int status,
            String reason) {
        reason(
                status,
                reason,
                b.put(
                        path,
                        TestEnrollments.body(
                                challenge.get("challengeId").asString(), pem, signature)));
    }

    private static AuditEvent only(RunningUi ui, String action, AuditOutcome outcome) {
        List<AuditEvent> rows =
                find(ui, action).stream().filter(e -> e.outcome() == outcome).toList();
        assertEquals(1, rows.size(), action + " " + outcome + ": " + rows);
        return rows.get(0);
    }

    private static String auditText(RunningUi ui) {
        return String.join(
                "\n",
                ui.bean(Database.class)
                        .jdbc()
                        .sql(
                                "SELECT COALESCE(details, '') || ' ' || COALESCE(error, '')"
                                        + " FROM audit_event")
                        .query(String.class)
                        .list());
    }
}
