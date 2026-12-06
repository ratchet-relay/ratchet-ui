package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.rule;
import static com.ratchetrelay.ui.controller.IssuerApiTest.chain;
import static com.ratchetrelay.ui.controller.IssuerApiTest.count;
import static com.ratchetrelay.ui.controller.IssuerApiTest.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.FakeCluster;
import com.ratchetrelay.ui.FakeClusterSource;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.TestEnrollments;
import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.config.SessionCertificates;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.certificate.SessionCertificate;
import com.ratchetrelay.ui.model.setting.AccessSetting;
import com.ratchetrelay.ui.model.setting.SettingSource;
import com.ratchetrelay.ui.service.AccessSettingService;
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
 * Wizard step 10 in mode {@code issued} through the whole app (u5.md section 4.2, U5c): the step's
 * states from the database across restarts, the session certificate lifetime stored as an admin's
 * value, the chain, the enrollment that activates the cluster and finishes setup in one
 * transaction, {@code not-admin} leaving the step at {@code enroll}, {@code DELETE} then mode
 * {@code uploaded}, and the refusals. The same against a server is in {@code FirstClusterIssuedIT}.
 */
public class FirstClusterIssuedTest {

    private static final String ROOT = "spiffe://example.org/user/root";
    private static final TestIssuerChains.Ca CLIENT_CA =
            TestIssuerChains.clientCa("clients-ca", Duration.ofDays(400));
    private static final String SERVER_CA =
            TestCertificates.pem(
                    List.of(
                            TestCertificates.ec("spiffe://example.org/user/x")
                                    .signedByCa()
                                    .make()
                                    .chain()
                                    .get(1)));
    private static final String STEP = "/api/setup/first-cluster";
    private static final String LOGIN =
            "{\"userName\":\"root\",\"password\":\"" + ClusterFixture.PASSWORD + "\"}";
    private static final String UNLOCK =
            "{\"method\":\"passphrase\",\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}";

    @TempDir Path temp;

    @Test
    void theWholeStepAcrossRestarts() {
        Path data = temp.resolve("data");
        long root;
        long id;

        try (RunningUi ui = start(data)) {
            root = ClusterFixture.setUpThroughFirstAccount(ui);
            assertEquals("todo", state(ui.browser()));

            // The pending cluster, its key and CSR, and the setting stored as root's value.
            JsonNode added = expect(201, ui.post(STEP, issuedBody("prod", 90L))).json();
            assertEquals("issuer", added.get("state").asString());
            assertTrue(added.get("requires").asString().contains("rr_certgen intermediate"));
            assertTrue(added.get("requires").asString().contains("rr_acl create-principal"));
            assertEquals("pending", added.get("cluster").get("state").asString());
            JsonNode waiting = added.get("issuer").get("waiting");
            assertTrue(waiting.get("csr").asString().contains("CERTIFICATE REQUEST"));
            assertTrue(
                    waiting.get("command").asString().contains("--domain=example.org"),
                    waiting.toString());
            id = added.get("cluster").get("id").asLong();
            assertEquals(
                    SettingSource.ADMIN,
                    ui.bean(AccessSettingService.class)
                            .settings()
                            .get(AccessSetting.SESSION_CERT_MINUTES)
                            .source());
            assertEquals(
                    Duration.ofMinutes(90),
                    ui.bean(AccessSettingService.class).current().sessionCertificate());
            AuditEvent setting = only(ui, "settings.session-cert", AuditOutcome.OK);
            assertEquals(root, setting.userId().orElseThrow());
            assertEquals("90", setting.details().get("new"));

            // A second first cluster, in either mode, waits for this one to go.
            reason(409, "state", ui.post(STEP, issuedBody("other", null)));
            reason(409, "state", ui.post(STEP, uploadedBody()));
            assertEquals("todo", ui.get("/api/setup").step("FIRST_CLUSTER"));
        }

        // A restart: a new token; the step is still at the chain. The CSR is shown to root only.
        X509Certificate intermediate;

        try (RunningUi ui = start(data)) {
            RunningUi.Browser tokenOnly = ui.freshClient();
            tokenOnly.openSetupSession();
            JsonNode before = expect(200, tokenOnly.get(STEP)).json();
            assertEquals("issuer", before.get("state").asString());
            assertFalse(before.has("cluster"));
            assertFalse(before.has("issuer"));

            signIn(ui.browser());
            JsonNode step = expect(200, ui.get(STEP)).json();
            assertEquals(id, step.get("cluster").get("id").asLong());
            intermediate =
                    TestIssuerChains.intermediate(
                                    CLIENT_CA,
                                    TestIssuerChains.csrKey(
                                            step.get("issuer")
                                                    .get("waiting")
                                                    .get("csr")
                                                    .asString()))
                            .domain("example.org")
                            .make();

            // A chain that is not the CSR's: refused, still at the chain.
            X509Certificate other =
                    TestIssuerChains.intermediate(CLIENT_CA, TestIssuerChains.keyPair().getPublic())
                            .domain("example.org")
                            .make();
            reason(
                    400,
                    "issuer-key-mismatch",
                    ui.put(
                            STEP + "/issuer",
                            chain(TestIssuerChains.pem(other, CLIENT_CA.certificate()))));
            assertEquals("issuer", state(ui.browser()));

            JsonNode taken =
                    expect(
                                    200,
                                    ui.put(
                                            STEP + "/issuer",
                                            chain(
                                                    TestIssuerChains.pem(
                                                            intermediate,
                                                            CLIENT_CA.certificate()))))
                            .json();
            assertEquals("enroll", taken.get("state").asString());
            assertTrue(taken.get("issuer").get("active").has("notAfter"), taken.toString());
            assertEquals("enroll", state(ui.browser()));
        }

        // Another restart: the step is at the enrollment; challenges were in memory.
        try (RunningUi ui = start(data)) {
            FakeCluster fake = ui.bean(FakeCluster.class);
            fake.groups(List.of());
            RunningUi.Browser b = ui.browser();
            b.openSetupSession();
            assertEquals("enroll", state(b));
            expect(200, b.post("/api/auth/login", LOGIN));

            // The session starts locked: unlock first.
            assertEquals(423, b.post(STEP + "/challenge", "").status());
            expect(200, b.post("/api/session/unlock", UNLOCK));

            // Root's rule is not admin on *: refused, nothing saved, setup still open.
            fake.acls(1, List.of(rule(ROOT, "*", "monitor")));
            TestEnrollments.Leaf leaf = TestEnrollments.leaf(CLIENT_CA, ROOT).make();
            JsonNode refused = reason(403, "not-admin", enroll(b, leaf));
            assertTrue(refused.get("detail").asString().contains("rr_acl create-principal"));
            assertEquals("enroll", state(b));
            assertEquals("setup", ui.get("/api/setup").json().get("mode").asString());
            assertEquals(0, count(ui, "SELECT COUNT(*) FROM user_cert"));
            assertEquals(
                    1,
                    count(ui, "SELECT COUNT(*) FROM cluster WHERE state = 'pending'"),
                    "pending");
            assertTrue(find(ui, "setup.finish").isEmpty());

            // A B upload is not taken here.
            reason(
                    400,
                    "invalid",
                    b.put(
                            STEP + "/certificate",
                            "{\"format\":\"pem\",\"certificate\":\"x\",\"privateKey\":\"y\"}"));

            // Admin on *: the enrollment, the activation and the end of setup together.
            fake.acls(2, List.of(rule(ROOT, "*", "admin")));
            int before = fake.connects();
            JsonNode done = expect(201, enroll(b, leaf)).json();
            assertEquals("done", done.get("mode").asString());
            assertEquals("done", ui.get("/api/setup").json().get("mode").asString());
            AuditEvent finish = only(ui, "setup.finish", AuditOutcome.OK);
            assertEquals(root, finish.userId().orElseThrow());
            assertEquals(id, finish.clusterId().orElseThrow());
            only(ui, "cluster.activate", AuditOutcome.OK);
            only(ui, "certificate.enroll", AuditOutcome.OK);

            // The session is an admin now and uses the cluster with the check's session
            // certificate, made for the stored lifetime.
            assertEquals(
                    "active",
                    expect(200, b.get("/api/clusters/" + id)).json().get("state").asString());
            expect(200, b.get("/api/admin/settings"));
            expect(200, b.get("/api/clusters/" + id + "/groups"));
            assertEquals(before + 1, fake.connects(), "the check's client is pooled");
            SessionCertificate kept =
                    ui.bean(SessionCertificates.class)
                            .find(b.cookie("JSESSIONID"), id)
                            .orElseThrow();
            Instant end = kept.certificate().getNotAfter().toInstant();
            Instant expected = Instant.now().plus(Duration.ofMinutes(90));
            assertTrue(
                    Duration.between(end, expected).abs().compareTo(Duration.ofMinutes(2)) < 0,
                    "90 minutes: " + end);

            // The step is over: its requests are refused.
            assertNotEquals(201, b.post(STEP, issuedBody("again", null)).status());
            assertNotEquals(204, b.delete(STEP).status());
        }
    }

    @Test
    void deleteThenUploaded() {
        try (RunningUi ui = start(temp.resolve("data"))) {
            ClusterFixture.setUpThroughFirstAccount(ui);
            long id =
                    expect(201, ui.post(STEP, issuedBody("prod", null)))
                            .json()
                            .get("cluster")
                            .get("id")
                            .asLong();
            assertEquals(
                    SettingSource.BUILT_IN,
                    ui.bean(AccessSettingService.class)
                            .settings()
                            .get(AccessSetting.SESSION_CERT_MINUTES)
                            .source(),
                    "left out: nothing stored");

            expect(204, ui.delete(STEP));
            assertEquals("todo", state(ui.browser()));
            assertEquals(0, count(ui, "SELECT COUNT(*) FROM cluster"));
            assertEquals(0, count(ui, "SELECT COUNT(*) FROM cluster_issuer"));
            AuditEvent deleted = only(ui, "cluster.delete", AuditOutcome.OK);
            assertEquals(Long.toString(id), deleted.target().orElseThrow());
            reason(409, "state", ui.delete(STEP));

            // Mode uploaded finishes the step in one request, as before.
            FakeCluster fake = ui.bean(FakeCluster.class);
            fake.acls(1, List.of(rule(ROOT, "*", "admin")));
            expect(201, ui.post(STEP, uploadedBody()));
            assertEquals("done", ui.get("/api/setup").json().get("mode").asString());
        }
    }

    @Test
    void refusals() {
        try (RunningUi ui = start(temp.resolve("data"))) {
            ClusterFixture.setUpThroughFirstAccount(ui);

            // Nothing pending: the step's later requests have nothing to act on.
            reason(409, "state", ui.put(STEP + "/issuer", chain("x")));
            reason(409, "state", ui.post(STEP + "/challenge", ""));
            reason(409, "state", ui.put(STEP + "/certificate", "{\"format\":\"enrollment\"}"));
            reason(409, "state", ui.delete(STEP));

            // A lifetime out of bounds, a certificate, no trust domain: nothing saved.
            reason(400, "invalid", ui.post(STEP, issuedBody("prod", 4L)));
            reason(400, "invalid", ui.post(STEP, issuedBody("prod", 721L)));
            reason(
                    400,
                    "invalid",
                    ui.post(
                            STEP,
                            issuedBody("prod", null)
                                    .replace("}", ",\"certificate\":{\"format\":\"pem\"}}")));
            reason(
                    400,
                    "invalid",
                    ui.post(
                            STEP,
                            ClusterFixture.issuedBody(
                                    "prod", List.of("127.0.0.1:1"), SERVER_CA, null)));
            assertEquals(0, count(ui, "SELECT COUNT(*) FROM cluster"));
            assertEquals(0, count(ui, "SELECT COUNT(*) FROM setting WHERE name LIKE 'issuer.%'"));
            assertTrue(find(ui, "settings.session-cert").isEmpty());

            // Locked: refused before anything is saved.
            expect(204, ui.post("/api/session/lock", ""));
            assertEquals(423, ui.post(STEP, issuedBody("prod", 30L)).status());
            assertEquals(0, count(ui, "SELECT COUNT(*) FROM cluster"));
            assertTrue(find(ui, "settings.session-cert").isEmpty());
            expect(200, ui.post("/api/session/unlock", UNLOCK));
            expect(201, ui.post(STEP, issuedBody("prod", 30L)));

            // A setup session not signed in as the first account acts on nothing.
            RunningUi.Browser tokenOnly = ui.freshClient();
            tokenOnly.openSetupSession();
            assertEquals("issuer", state(tokenOnly));
            reason(409, "state", tokenOnly.put(STEP + "/issuer", chain("x")));
            reason(409, "state", tokenOnly.post(STEP + "/challenge", ""));
            reason(409, "state", tokenOnly.delete(STEP));

            // A bad chain: refused, still at the chain.
            reason(400, "issuer-invalid", ui.put(STEP + "/issuer", chain("not a chain")));
            assertEquals("issuer", state(ui.browser()));

            // No challenge before the chain: the cluster has no active issuer yet.
            assertEquals(1, count(ui, "SELECT COUNT(*) FROM cluster"));
        }
    }

    private static RunningUi start(Path data) {
        return RunningUi.start(data, Map.of(), FakeClusterSource.class);
    }

    private static void signIn(RunningUi.Browser b) {
        b.openSetupSession();
        expect(200, b.post("/api/auth/login", LOGIN));
        expect(200, b.post("/api/session/unlock", UNLOCK));
    }

    private static String state(RunningUi.Browser b) {
        return expect(200, b.get(STEP)).json().get("state").asString();
    }

    /** The browser's side of the step's enrollment: a challenge, signed, then the {@code PUT}. */
    private static RunningUi.Reply enroll(RunningUi.Browser b, TestEnrollments.Leaf leaf) {
        JsonNode challenge = expect(201, b.post(STEP + "/challenge", "")).json();
        return b.put(
                STEP + "/certificate",
                TestEnrollments.body(
                        challenge.get("challengeId").asString(),
                        leaf.pem(),
                        TestEnrollments.sign(
                                leaf.key().getPrivate(), TestEnrollments.bytes(challenge))));
    }

    private static String issuedBody(String name, Long minutes) {
        String body =
                ClusterFixture.issuedBody(name, List.of("127.0.0.1:1"), SERVER_CA, "example.org");
        return minutes == null
                ? body
                : body.substring(0, body.length() - 1) + ",\"sessionCertMinutes\":" + minutes + "}";
    }

    private static String uploadedBody() {
        TestCertificates.Made cert = TestCertificates.ec(ROOT).signedByCa().make();
        return ClusterFixture.clusterBody(
                "prod",
                List.of("127.0.0.1:1"),
                TestCertificates.pem(List.of(cert.chain().get(1))),
                null,
                cert.certificatePem(),
                cert.keyPem());
    }

    private static JsonNode reason(int status, String reason, RunningUi.Reply reply) {
        assertEquals(status, reply.status(), reply.body());
        JsonNode json = reply.json();
        assertEquals(reason, json.get("reason").asString(), reply.body());
        return json;
    }

    private static AuditEvent only(RunningUi ui, String action, AuditOutcome outcome) {
        List<AuditEvent> rows =
                find(ui, action).stream().filter(e -> e.outcome() == outcome).toList();
        assertEquals(1, rows.size(), action + " " + outcome + ": " + rows);
        return rows.get(0);
    }
}
