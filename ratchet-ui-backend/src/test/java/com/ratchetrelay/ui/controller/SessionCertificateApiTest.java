package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.reason;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.rule;
import static com.ratchetrelay.ui.controller.IssuerApiTest.chain;
import static com.ratchetrelay.ui.controller.IssuerApiTest.exec;
import static com.ratchetrelay.ui.controller.IssuerApiTest.find;
import static com.ratchetrelay.ui.controller.IssuerApiTest.waitingKey;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.FakeCluster;
import com.ratchetrelay.ui.FakeClusterSource;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.config.SessionCertificates;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.certificate.SessionCertificate;
import com.ratchetrelay.ui.service.impl.CertificateUploadServiceImpl;
import com.ratchetrelay.ui.support.SpiffeIds;
import java.nio.file.Path;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The call path of clusters in mode {@code issued} through the whole app (u5.md sections 3.2 and
 * 3.3, U5b-1): session certificates made, kept, renewed at the start of a call without a new
 * client, cut to the enrollment's end, dropped by a lock and a rekey; the refusals before any call
 * (409 and 423); the setting {@code sessionCertMinutes}; {@code identity-in-use} on B uploads.
 * Enrollments are inserted directly and the cluster activated in the test until U5b-2.
 */
public class SessionCertificateApiTest {

    private static final String ANN = "spiffe://example.org/user/ann";
    private static final TestIssuerChains.Ca CLIENT_CA =
            TestIssuerChains.clientCa("clients-ca", Duration.ofDays(400));

    @TempDir Path temp;

    @Test
    void theCallPathOfAnIssuedCluster() {
        try (RunningUi ui = start(Map.of())) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            FakeCluster fake = ui.bean(FakeCluster.class);
            fake.acls(1, List.of(rule(ANN, "*", "admin")));
            fake.groups(List.of());
            SessionCertificates certificates = ui.bean(SessionCertificates.class);
            long id = IssuerApiTest.pending(ui, "prod");
            String groups = "/api/clusters/" + id + "/groups";

            // Pending: no one calls it, not even its creator, until it is active.
            reason(409, "cluster-pending", ui.get(groups));
            X509Certificate intermediate =
                    TestIssuerChains.intermediate(CLIENT_CA, waitingKey(ui, id))
                            .domain("example.org")
                            .make();
            expect(
                    200,
                    ui.put(
                            "/api/clusters/" + id + "/issuer",
                            chain(TestIssuerChains.pem(intermediate, CLIENT_CA.certificate()))));
            reason(409, "cluster-pending", ui.get(groups));
            ClusterFixture.activate(ui, id);

            // No enrollment: 409 no-certificate, saying to enroll.
            assertTrue(
                    reason(409, "no-certificate", ui.get(groups)).get("enroll").asBoolean(),
                    "the browser learns it must enroll");
            assertEquals(0, fake.connects());
            List<X509Certificate> enrolled = TestCertificates.ec(ANN).signedByCa().make().chain();
            ClusterFixture.enroll(ui, root, id, enrolled, true);

            // The first call makes the session certificate and a client over it.
            Instant before = Instant.now();
            expect(200, ui.get(groups));
            assertEquals(1, fake.connects());
            assertEquals(1, certificates.size());
            List<X509Certificate> presented = fake.presented();
            assertEquals(2, presented.size(), "the session certificate, then the intermediate");
            assertEquals(intermediate, presented.get(1));
            X509Certificate first = presented.get(0);
            assertEquals(ANN, SpiffeIds.principal(first).orElseThrow());
            assertEquals(intermediate.getSubjectX500Principal(), first.getIssuerX500Principal());
            assertWithin(before.plus(Duration.ofMinutes(60)), first.getNotAfter().toInstant());
            List<AuditEvent> issued = find(ui, "certificate.session-issued");
            assertEquals(1, issued.size());
            AuditEvent row = issued.get(0);
            assertEquals(AuditOutcome.OK, row.outcome());
            assertEquals(ANN, row.principal().orElseThrow());
            assertEquals(first.getSerialNumber().toString(16), row.details().get("serial"));
            assertEquals(
                    CertificateUploadServiceImpl.fingerprint(intermediate),
                    row.details().get("issuer-fingerprint"));

            // The next call reuses it: no new client, no new audit row.
            expect(200, ui.get(groups));
            assertEquals(1, fake.connects());
            assertEquals(first, fake.presented().get(0));

            // Due for renewal: the next call renews it; the client stays and presents the new one.
            String session = ui.browser().cookie("JSESSIONID");
            makeDue(certificates, session, id);
            expect(200, ui.get(groups));
            X509Certificate renewed = fake.presented().get(0);
            assertNotEquals(first.getSerialNumber(), renewed.getSerialNumber());
            assertEquals(1, fake.connects(), "a renewal keeps the client");
            assertEquals(1, find(ui, "certificate.session-issued").size(), "renewals at INFO");
            assertTrue(ui.logText().contains("Session certificate renewed"));

            // The lifetime is the setting, read at each issuance.
            expect(200, ui.put("/api/admin/settings", "{\"sessionCertMinutes\":5}"));
            makeDue(certificates, session, id);
            before = Instant.now();
            expect(200, ui.get(groups));
            SessionCertificate five = certificates.find(session, id).orElseThrow();
            assertWithin(before.plus(Duration.ofMinutes(5)), five.notAfter());
            assertWithin(before.plus(Duration.ofSeconds(200)), five.renewAt());

            // Cut to the enrollment's end.
            expect(200, ui.put("/api/admin/settings", "{\"reset\":[\"sessionCertMinutes\"]}"));
            Instant enrollmentEnd = Instant.now().plus(Duration.ofMinutes(10));
            exec(
                    ui,
                    "UPDATE user_cert SET not_after = "
                            + enrollmentEnd.toEpochMilli()
                            + " WHERE cluster_id = "
                            + id);
            makeDue(certificates, session, id);
            expect(200, ui.get(groups));
            assertWithin(enrollmentEnd, certificates.find(session, id).orElseThrow().notAfter());

            // An expired enrollment is refused before any call.
            exec(
                    ui,
                    "UPDATE user_cert SET not_after = "
                            + Instant.now().minusSeconds(1).toEpochMilli()
                            + " WHERE cluster_id = "
                            + id);
            assertTrue(
                    reason(409, "certificate-expired", ui.get(groups)).get("enroll").asBoolean());
            exec(
                    ui,
                    "UPDATE user_cert SET not_after = "
                            + Instant.now().plus(Duration.ofDays(20)).toEpochMilli()
                            + " WHERE cluster_id = "
                            + id);

            // A lock drops the certificate with the client; 423 until unlocked, then a new one.
            expect(204, ui.post("/api/session/lock", ""));
            assertEquals(0, certificates.size());
            assertEquals(423, ui.get(groups).status());
            ClusterReadApiTest.unlock(ui);
            expect(200, ui.get(groups));
            assertEquals(2, fake.connects());
            assertEquals(2, find(ui, "certificate.session-issued").size());

            // A rekey's upload drops the cluster's certificates and clients; the next call is under
            // the new intermediate.
            expect(201, ui.post("/api/clusters/" + id + "/issuer/rekey", ""));
            X509Certificate second =
                    TestIssuerChains.intermediate(CLIENT_CA, waitingKey(ui, id))
                            .domain("example.org")
                            .make();
            expect(
                    200,
                    ui.put(
                            "/api/clusters/" + id + "/issuer",
                            chain(TestIssuerChains.pem(second, CLIENT_CA.certificate()))));
            assertEquals(0, certificates.size());
            expect(200, ui.get(groups));
            assertEquals(3, fake.connects());
            assertEquals(second, fake.presented().get(1));

            // An ended intermediate, then none: refused before any call.
            exec(
                    ui,
                    "UPDATE cluster_issuer SET not_after = "
                            + Instant.now().minusSeconds(1).toEpochMilli()
                            + " WHERE cluster_id = "
                            + id);
            reason(409, "issuer-expired", ui.get(groups));
            exec(ui, "DELETE FROM cluster_issuer WHERE cluster_id = " + id);
            reason(409, "no-issuer", ui.get(groups));
            assertEquals(3, fake.connects());

            // Another user without an enrollment there.
            RunningUi.Browser bob = ClusterFixture.user(ui, "bob");
            assertTrue(reason(409, "no-certificate", bob.get(groups)).get("enroll").asBoolean());

            // Nothing secret in the audit log or the log.
            for (AuditEvent e : find(ui, "certificate.session-issued")) {
                assertFalse(e.details().toString().contains("PRIVATE"));
            }

            assertFalse(ui.logText().contains("PRIVATE KEY"));
        }
    }

    @Test
    void theSessionCertificateLifetimeIsASetting() {
        try (RunningUi ui = start(Map.of())) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            JsonNode settings = expect(200, ui.get("/api/admin/settings")).json();
            assertEquals(60, settings.get("sessionCertMinutes").asInt());
            assertEquals("built-in", settings.get("sources").get("sessionCertMinutes").asString());
            reason(400, "invalid", ui.put("/api/admin/settings", "{\"sessionCertMinutes\":4}"));
            reason(400, "invalid", ui.put("/api/admin/settings", "{\"sessionCertMinutes\":721}"));
            JsonNode changed =
                    expect(200, ui.put("/api/admin/settings", "{\"sessionCertMinutes\":720}"))
                            .json();
            assertEquals(720, changed.get("sessionCertMinutes").asInt());
            assertEquals("admin", changed.get("sources").get("sessionCertMinutes").asString());
            AuditEvent audited = find(ui, "settings.session-cert").get(0);
            assertEquals("issuer.session-cert-minutes", audited.details().get("setting"));
            assertEquals("720", audited.details().get("new"));
            JsonNode reset =
                    expect(
                                    200,
                                    ui.put(
                                            "/api/admin/settings",
                                            "{\"reset\":[\"sessionCertMinutes\"]}"))
                            .json();
            assertEquals(60, reset.get("sessionCertMinutes").asInt());
        }

        try (RunningUi ui =
                start(Map.of("ratchet.ui.issuer.session-cert-minutes", "15"), "other")) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            JsonNode settings = expect(200, ui.get("/api/admin/settings")).json();
            assertEquals(15, settings.get("sessionCertMinutes").asInt());
            assertEquals("property", settings.get("sources").get("sessionCertMinutes").asString());
            assertEquals(15, settings.get("defaults").get("sessionCertMinutes").asInt());
        }
    }

    @Test
    void oneUserPerIdentityOnUploads() {
        try (RunningUi ui = start(Map.of())) {
            long root = ClusterFixture.setUp(ui);
            long id =
                    ClusterReadApiTest.clusterWithCertificate(
                            ui, root, "prod", Instant.now().plusSeconds(3600));
            ui.bean(FakeCluster.class).acls(1, List.of(rule(ANN, "*", "monitor")));
            RunningUi.Browser bob = ClusterFixture.user(ui, "bob");
            long bobId = ClusterFixture.id(bob);
            TestCertificates.Made same = TestCertificates.ec(ANN).make();
            String body = ClusterFixture.pemBody(same.certificatePem(), same.keyPem());
            String path = "/api/clusters/" + id + "/certificate";
            int connects = ui.bean(FakeCluster.class).connects();

            JsonNode refused = reason(409, "identity-in-use", bob.put(path, body));
            assertFalse(refused.toString().contains("root"), "the other user is not named");
            assertEquals(
                    connects, ui.bean(FakeCluster.class).connects(), "refused before connecting");
            AuditEvent row =
                    find(ui, "certificate.upload").stream()
                            .filter(e -> e.outcome() == AuditOutcome.FAILED)
                            .findFirst()
                            .orElseThrow();
            assertEquals(bobId, row.userId().orElseThrow());
            assertEquals("identity-in-use", row.details().get("reason"));
            assertEquals(Long.toString(root), row.details().get("other-user"));

            // The holder replaces their own.
            expect(200, ui.put(path, body));
            // Another identity is fine for bob.
            TestCertificates.Made own = TestCertificates.ec("spiffe://example.org/user/bob").make();
            expect(201, bob.put(path, ClusterFixture.pemBody(own.certificatePem(), own.keyPem())));
        }
    }

    private RunningUi start(Map<String, String> properties) {
        return start(properties, "data");
    }

    private RunningUi start(Map<String, String> properties, String dir) {
        return RunningUi.start(temp.resolve(dir), properties, FakeClusterSource.class);
    }

    /** Makes the session's certificate due, as a clock past two thirds of its life would. */
    private static void makeDue(SessionCertificates certificates, String session, long id) {
        SessionCertificate c = certificates.find(session, id).orElseThrow();
        certificates.put(session, c.toBuilder().renewAt(Instant.now().minusSeconds(1)).build());
    }

    private static void assertWithin(Instant expected, Instant actual) {
        assertTrue(
                Duration.between(expected, actual).abs().compareTo(Duration.ofSeconds(5)) < 0,
                actual + " is not near " + expected);
    }
}
