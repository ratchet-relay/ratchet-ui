package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.ClusterFixture.clusterBody;
import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.config.ClientPool;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.UnlockedKeys;
import com.ratchetrelay.ui.crypto.PrivateKeySeal;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.model.certificate.CertificateInfo;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AuditService;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Clusters and certificates through the REST API without a server (whole app on SQLite): who may
 * add, the locked session, the checks, a cluster that cannot be reached, and the last unlock method
 * kept while a key is stored. The flows against a real server are in {@code ClusterIT}.
 */
public class ClusterApiTest {

    private static final String ANN = "spiffe://example.org/user/ann";
    private static final TestCertificates.Made CERT = TestCertificates.ec(ANN).signedByCa().make();
    private static final String CA = TestCertificates.pem(List.of(CERT.chain().get(1)));

    @TempDir Path temp;

    @Test
    void addingNeedsAnAdminAnUnlockedSessionAndAReachableCluster() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long root = ClusterFixture.setUp(ui);
            assertEquals(0, expect(200, ui.get("/api/clusters")).json().size());
            String body =
                    clusterBody(
                            "prod",
                            List.of("127.0.0.1:1"),
                            CA,
                            null,
                            CERT.certificatePem(),
                            CERT.keyPem());
            assertEquals(403, ui.post("/api/clusters", body).status(), "UI admins only");
            ui.admins().grant(root);

            expect(204, ui.post("/api/session/lock", ""));
            RunningUi.Reply locked = ui.post("/api/clusters", body);
            assertEquals(423, locked.status());
            assertEquals("locked", locked.json().get("reason").asString());
            assertEquals("passphrase", locked.json().get("unlockWith").get(0).asString());
            expect(
                    200,
                    ui.post(
                            "/api/session/unlock",
                            "{\"method\":\"passphrase\",\"passphrase\":\""
                                    + RunningUi.PASSPHRASE
                                    + "\"}"));

            assertEquals(
                    "invalid",
                    ui.post("/api/clusters", body.replace("\"uploaded\"", "\"issued\""))
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(
                    "invalid",
                    ui.post(
                                    "/api/clusters",
                                    clusterBody(
                                            "prod",
                                            List.of("no-port"),
                                            CA,
                                            null,
                                            CERT.certificatePem(),
                                            CERT.keyPem()))
                            .json()
                            .get("reason")
                            .asString());
            RunningUi.Reply encrypted =
                    ui.post(
                            "/api/clusters",
                            clusterBody(
                                    "prod",
                                    List.of("127.0.0.1:1"),
                                    CA,
                                    null,
                                    CERT.certificatePem(),
                                    "-----BEGIN ENCRYPTED PRIVATE KEY-----\nAAAA\n-----END ENCRYPTED PRIVATE KEY-----"));
            assertEquals(400, encrypted.status());
            assertEquals("certificate-invalid", encrypted.json().get("reason").asString());
            assertTrue(encrypted.json().get("detail").asString().contains("openssl pkcs8"));

            RunningUi.Reply unreachable = ui.post("/api/clusters", body);
            assertEquals(502, unreachable.status(), unreachable.body());
            assertEquals("connection-failed", unreachable.json().get("reason").asString());
            assertEquals(0, ui.get("/api/clusters").json().size(), "nothing saved");
            List<AuditEvent> failed =
                    ui.bean(AuditService.class)
                            .find(AuditQuery.builder().action("cluster.create").build());
            assertEquals(AuditOutcome.FAILED, failed.get(0).outcome());
            assertEquals("connection-failed", failed.get(0).details().get("reason"));
            assertEquals(ANN, failed.get(0).principal().orElseThrow());
            assertEquals(
                    "spiffe://example.org/node/*",
                    failed.get(0).details().get("identity"),
                    "proposed from the certificate's trust domain");

            String keyBody = CERT.keyPem().split("\n")[1];
            assertFalse(ui.logText().contains(keyBody), "the key never reaches the log");
            String audit =
                    ui.bean(Database.class)
                            .jdbc()
                            .sql(
                                    "SELECT COALESCE(details, '') || COALESCE(error, '') "
                                            + "FROM audit_event")
                            .query(String.class)
                            .list()
                            .toString();
            assertFalse(audit.contains(keyBody), "nor the audit log");
        }
    }

    @Test
    void certificatesMeAndTheLastUnlockMethod() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long root = ClusterFixture.setUp(ui);
            Instant now = Instant.now();
            Cluster prod =
                    ui.bean(ClusterRepository.class)
                            .insert(
                                    Cluster.builder()
                                            .name("prod")
                                            .mode(ClusterMode.UPLOADED)
                                            .nodes(List.of("127.0.0.1:1"))
                                            .serverCa(CA)
                                            .serverIdentity("spiffe://example.org/node/*")
                                            .createdAt(now)
                                            .updatedAt(now)
                                            .build());
            String path = "/api/clusters/" + prod.id();

            JsonCheck.reason(404, "not-found", ui.get("/api/clusters/999/me"));
            JsonCheck.reason(409, "no-certificate", ui.get(path + "/me"));
            JsonCheck.reason(404, "not-found", ui.get(path + "/certificate"));
            JsonCheck.reason(404, "not-found", ui.delete(path + "/certificate"));
            JsonNodeList list = new JsonNodeList(expect(200, ui.get("/api/clusters")));
            assertEquals("prod", list.first("name"));
            assertTrue(list.firstIsNull("certificate"));
            assertEquals(prod.id(), expect(200, ui.get(path)).json().get("id").asLong());

            // A user with no unlock method cannot upload: their key would have nothing to wrap it.
            RunningUi.Browser frank = ui.freshClient();
            expect(
                    201,
                    frank.post(
                            "/api/auth/register",
                            "{\"userName\":\"frank\",\"password\":\""
                                    + ClusterFixture.PASSWORD
                                    + "\"}"));
            JsonCheck.reason(
                    409,
                    "no-unlock-method",
                    frank.put(
                            path + "/certificate",
                            ClusterFixture.pemBody(CERT.certificatePem(), CERT.keyPem())));

            // A stored private key keeps the last method that unlocks. Sealed as an upload would,
            // with the session's
            // data key, so the pool's path opens it.
            String session = ui.browser().cookie("JSESSIONID");
            byte[] dataKey = ui.bean(UnlockedKeys.class).dataKey(session, root).orElseThrow();
            String sealed =
                    ui.bean(PrivateKeySeal.class).seal(root, prod.id(), CERT.key(), dataKey);
            UserCertificate stored =
                    UserCertificate.builder(root, prod.id())
                            .info(
                                    CertificateInfo.builder()
                                            .spiffeId(ANN)
                                            .subject("CN=x")
                                            .issuer("CN=x")
                                            .serialNumber("1")
                                            .notBefore(now)
                                            .notAfter(now.plusSeconds(3600))
                                            .fingerprintSha256("ab".repeat(32))
                                            .chainLength(2)
                                            .keyAlgorithm("EC P-256")
                                            .build())
                            .certificate(CERT.certificatePem())
                            .privateKey(sealed)
                            .adminAll(false)
                            .createdAt(now)
                            .updatedAt(now)
                            .build();
            ui.bean(UserCertRepository.class).save(stored);
            JsonCheck.reason(409, "last-unlock-method", ui.delete("/api/session/passphrase"));
            assertEquals(
                    AuditOutcome.DENIED,
                    ui.bean(AuditService.class)
                            .find(AuditQuery.builder().action("passphrase.delete").build())
                            .get(0)
                            .outcome());
            assertEquals(
                    ANN,
                    expect(200, ui.get(path + "/certificate")).json().get("spiffeId").asString());
            assertEquals(
                    ANN, new JsonNodeList(ui.get("/api/clusters")).firstCertificate("spiffeId"));

            JsonCheck.reason(502, "connection-failed", ui.get(path + "/me"));
            JsonCheck.reason(502, "connection-failed", ui.delete(path), "a proof is read first");
            assertEquals(
                    0,
                    ui.bean(ClientPool.class).size(),
                    "a failed build leaves nothing in the pool");
            expect(204, ui.post("/api/session/lock", ""));
            JsonCheck.reason(423, "locked", ui.get(path + "/me"));
            expect(
                    200,
                    ui.post(
                            "/api/session/unlock",
                            "{\"method\":\"passphrase\",\"passphrase\":\""
                                    + RunningUi.PASSPHRASE
                                    + "\"}"));
            expect(204, ui.delete(path + "/certificate"));
            assertTrue(ui.bean(UserCertRepository.class).find(root, prod.id()).isEmpty());
            AuditEvent deleted =
                    ui.bean(AuditService.class)
                            .find(
                                    AuditQuery.builder()
                                            .clusterId(prod.id())
                                            .action("certificate.delete")
                                            .build())
                            .get(0);
            assertEquals(ANN, deleted.principal().orElseThrow());
            expect(204, ui.delete("/api/session/passphrase"));
        }
    }

    /** Small checks of a problem reply. */
    private static final class JsonCheck {

        static void reason(int status, String reason, RunningUi.Reply reply) {
            reason(status, reason, reply, reply.body());
        }

        static void reason(int status, String reason, RunningUi.Reply reply, String message) {
            assertEquals(status, reply.status(), message + ": " + reply.body());
            assertEquals(reason, reply.json().get("reason").asString(), reply.body());
        }
    }

    /** The cluster list. */
    private static final class JsonNodeList {

        private final RunningUi.Reply reply;

        JsonNodeList(RunningUi.Reply reply) {
            this.reply = reply;
        }

        String first(String field) {
            return reply.json().get(0).get(field).asString();
        }

        boolean firstIsNull(String field) {
            return reply.json().get(0).get(field).isNull();
        }

        String firstCertificate(String field) {
            return reply.json().get(0).get("certificate").get(field).asString();
        }
    }
}
