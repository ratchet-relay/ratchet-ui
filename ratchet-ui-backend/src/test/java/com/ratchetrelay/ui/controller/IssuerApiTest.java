package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.ClusterFixture.issuedBody;
import static com.ratchetrelay.ui.ClusterFixture.json;
import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.crypto.IssuerKey;
import com.ratchetrelay.ui.crypto.IssuerKeySeal;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.model.issuer.IssuerState;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.service.AuditService;
import java.nio.file.Path;
import java.security.PublicKey;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * Clusters in mode {@code issued} and their issuers through the whole app (u5.md sections 2 and
 * 4.1): a pending cluster with its key and CSR, who sees and acts on it, the signed chain and its
 * refusals, rekey and discard, the audit rows, and no secret anywhere.
 */
public class IssuerApiTest {

    private static final TestIssuerChains.Ca SERVER_CA =
            TestIssuerChains.clientCa("nodes-ca", Duration.ofDays(400));
    private static final String SERVER_CA_PEM = TestIssuerChains.pem(SERVER_CA.certificate());
    private static final List<String> NODES = List.of("127.0.0.1:1");

    @TempDir Path temp;

    @Test
    void aPendingClusterWithItsKeyAndCsr() throws SQLException {
        Path data = temp.resolve("data");

        try (RunningUi ui = RunningUi.start(data)) {
            long root = ClusterFixture.setUp(ui);
            RunningUi.Browser bob = ClusterFixture.user(ui, "bob");
            RunningUi.Browser carol = ClusterFixture.user(ui, "carol");
            String body = issuedBody("prod", NODES, SERVER_CA_PEM, "example.org");
            assertEquals(403, ui.post("/api/clusters", body).status(), "UI admins only");
            ui.admins().grant(root);
            ui.admins().grant(ClusterFixture.id(carol));

            expect(204, ui.post("/api/session/lock", ""));
            assertEquals(423, ui.post("/api/clusters", body).status());
            ClusterReadApiTest.unlock(ui);

            JsonNode withCertificate =
                    ui.post(
                                    "/api/clusters",
                                    body.replace(
                                            "}",
                                            ",\"certificate\":"
                                                    + ClusterFixture.pemBody("x", "y")
                                                    + "}"))
                            .json();
            assertEquals("invalid", withCertificate.get("reason").asString());
            assertEquals(
                    "invalid",
                    ui.post(
                                    "/api/clusters",
                                    issuedBody("prod", NODES, SERVER_CA_PEM, "Example.ORG"))
                            .json()
                            .get("reason")
                            .asString(),
                    "a trust domain is lower case");

            JsonNode created = expect(201, ui.post("/api/clusters", body)).json();
            assertFalse(created.has("certificate"));
            assertFalse(created.has("me"));
            JsonNode cluster = created.get("cluster");
            long id = cluster.get("id").asLong();
            assertEquals("issued", cluster.get("mode").asString());
            assertEquals("pending", cluster.get("state").asString());
            assertEquals("spiffe://example.org/node/*", cluster.get("serverIdentity").asString());
            assertFalse(cluster.get("issuer").get("ready").asBoolean());
            JsonNode issuer = created.get("issuer");
            assertTrue(issuer.get("active").isNull());
            JsonNode waiting = issuer.get("waiting");
            assertEquals(
                    "rr_certgen intermediate --csr=ratchet-ui-prod.csr --name=ratchet-ui-prod"
                            + " --domain=example.org",
                    waiting.get("command").asString());
            assertEquals("ratchet-ui-prod.csr", waiting.get("csrFile").asString());
            assertEquals("ratchet-ui-prod-chain.pem", waiting.get("chainFile").asString());
            assertTrue(waiting.get("notice").asString().contains("admin IDs included"));
            PublicKey key = TestIssuerChains.csrKey(waiting.get("csr").asString());
            assertEquals(IssuerKey.publicKeySha256(key), waiting.get("publicKeySha256").asString());

            // The key is sealed in the database and opens in its own row only.
            Issuer row =
                    ui.bean(IssuerRepository.class).find(id, IssuerState.WAITING).orElseThrow();
            String sealed = ui.bean(IssuerRepository.class).sealedKey(row.id()).orElseThrow();
            ui.bean(IssuerKeySeal.class).open(id, row.id(), sealed, key);

            // Who sees it: UI admins and its creator.
            assertEquals(
                    "pending",
                    expect(200, ui.get("/api/clusters")).json().get(0).get("state").asString());
            assertEquals(0, expect(200, bob.get("/api/clusters")).json().size());
            assertEquals(404, bob.get("/api/clusters/" + id).status());
            assertEquals(404, bob.get("/api/clusters/" + id + "/issuer").status());
            assertEquals(1, expect(200, carol.get("/api/clusters")).json().size());
            ClusterReadApiTest.reason(
                    409, "cluster-pending", carol.get("/api/clusters/" + id + "/issuer"));
            expect(200, ui.get("/api/clusters/" + id + "/issuer"));

            // Without a trust domain: refused, so every intermediate asked for is constrained.
            JsonNode bare =
                    ClusterReadApiTest.reason(
                            400,
                            "invalid",
                            ui.post(
                                    "/api/clusters",
                                    issuedBody("open", NODES, SERVER_CA_PEM, null)));
            assertTrue(bare.get("detail").asString().contains("trustDomain"));
            // A server identity alone gives the trust domain.
            JsonNode open =
                    expect(
                                    201,
                                    ui.post(
                                            "/api/clusters",
                                            issuedBody("open", NODES, SERVER_CA_PEM, null)
                                                    .replace(
                                                            "}",
                                                            ",\"serverIdentity\":"
                                                                    + "\"spiffe://other.example/node/n1\"}")))
                            .json();
            assertEquals(
                    "spiffe://other.example/node/n1",
                    open.get("cluster").get("serverIdentity").asString());
            assertTrue(
                    open.get("issuer")
                            .get("waiting")
                            .get("command")
                            .asString()
                            .endsWith("--domain=other.example"));

            List<AuditEvent> creates = find(ui, "cluster.create");
            assertEquals(2, creates.size());
            AuditEvent create = creates.get(creates.size() - 1);
            assertEquals(AuditOutcome.OK, create.outcome());
            assertEquals("issued", create.details().get("mode"));
            assertEquals("pending", create.details().get("state"));
            List<AuditEvent> made = find(ui, "issuer.key-made");
            assertEquals(2, made.size());
            AuditEvent first = made.get(made.size() - 1);
            assertEquals(Long.toString(row.id()), first.details().get("issuer-id"));
            assertEquals("database", first.details().get("key-store"));
            assertEquals("false", first.details().get("rekey"));
            assertEquals(row.publicKeySha256(), first.details().get("public-key-sha256"));

            // No secret anywhere: the sealed key and the CSR stay out of the audit and the log.
            String audit = expect(200, ui.get("/api/admin/audit")).body();
            assertFalse(audit.contains(sealed));
            assertFalse(audit.contains("CERTIFICATE REQUEST"));
            assertFalse(ui.logText().contains(sealed));
            assertFalse(ui.logText().contains("PRIVATE KEY"));

            // The database keeps every cluster's identity.
            try (Connection c = RunningUi.connect(data);
                    Statement s = c.createStatement()) {
                assertThrows(
                        SQLException.class,
                        () -> s.executeUpdate("UPDATE cluster SET server_identity = NULL"));
            }
        }
    }

    @Test
    void theSignedChainIsCheckedThenTakenAndRekeyed() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            long id = pending(ui, "prod");
            String path = "/api/clusters/" + id + "/issuer";
            TestIssuerChains.Ca ca = TestIssuerChains.clientCa("clients-ca", Duration.ofDays(400));
            PublicKey key = waitingKey(ui, id);

            ClusterReadApiTest.reason(
                    400,
                    "issuer-invalid",
                    ui.put(
                            path,
                            chain(
                                    TestIssuerChains.pem(
                                            TestIssuerChains.intermediate(ca, key).make()))));
            ClusterReadApiTest.reason(
                    400,
                    "issuer-key-mismatch",
                    ui.put(
                            path,
                            chain(
                                    TestIssuerChains.intermediate(
                                                    ca, TestIssuerChains.keyPair().getPublic())
                                            .chain())));
            ClusterReadApiTest.reason(
                    400,
                    "issuer-invalid",
                    ui.put(
                            path,
                            chain(TestIssuerChains.intermediate(ca, key).pathLength(1).chain())));
            ClusterReadApiTest.reason(400, "invalid", ui.put(path, "{}"));
            List<AuditEvent> failed = find(ui, "issuer.upload");
            assertEquals(3, failed.size());
            assertEquals(AuditOutcome.FAILED, failed.get(0).outcome());
            assertEquals("issuer-invalid", failed.get(0).details().get("reason"));

            String firstChain =
                    TestIssuerChains.intermediate(ca, key).domain("example.org").chain();
            JsonNode taken = expect(200, ui.put(path, chain(firstChain))).json();
            JsonNode active = taken.get("active");
            assertTrue(taken.get("waiting").isNull());
            assertEquals("example.org", active.get("nameConstraint").asString());
            assertEquals("database", active.get("keyStore").asString());
            assertEquals("CN=clients-ca", active.get("anchor").get("subject").asString());
            assertEquals(0, taken.get("warnings").size(), taken.toString());
            String firstFingerprint = active.get("fingerprintSha256").asString();
            JsonNode cluster = expect(200, ui.get("/api/clusters/" + id)).json();
            assertTrue(cluster.get("issuer").get("ready").asBoolean());
            assertEquals("pending", cluster.get("state").asString(), "active only once enrolled");
            AuditEvent ok = find(ui, "issuer.upload").get(0);
            assertEquals(AuditOutcome.OK, ok.outcome());
            assertEquals(firstFingerprint, ok.details().get("fingerprint"));
            assertEquals("example.org", ok.details().get("name-constraint"));
            assertFalse(ok.details().containsKey("replaced"));

            ClusterReadApiTest.reason(409, "state", ui.put(path, chain(firstChain)));

            // A rekey: a second key waits next to the active one.
            JsonNode rekeyed = expect(201, ui.post(path + "/rekey", "")).json();
            assertEquals(
                    firstFingerprint, rekeyed.get("active").get("fingerprintSha256").asString());
            assertFalse(rekeyed.get("waiting").isNull());
            ClusterReadApiTest.reason(409, "exists", ui.post(path + "/rekey", ""));
            assertEquals("true", find(ui, "issuer.key-made").get(0).details().get("rekey"));
            ClusterReadApiTest.reason(400, "issuer-key-mismatch", ui.put(path, chain(firstChain)));

            PublicKey second = waitingKey(ui, id);
            JsonNode swapped =
                    expect(
                                    200,
                                    ui.put(
                                            path,
                                            chain(
                                                    TestIssuerChains.intermediate(ca, second)
                                                            .chain())))
                            .json();
            assertNotEquals(
                    firstFingerprint, swapped.get("active").get("fingerprintSha256").asString());
            assertTrue(swapped.get("active").get("nameConstraint").isNull());
            assertTrue(swapped.get("waiting").isNull());
            assertTrue(swapped.get("warnings").get(0).asString().contains("no --domain"));
            AuditEvent replaced = find(ui, "issuer.upload").get(0);
            assertEquals(firstFingerprint, replaced.details().get("replaced"));
            assertTrue(replaced.details().get("warning").contains("no --domain"));
            assertEquals(
                    1,
                    count(ui, "SELECT COUNT(*) FROM cluster_issuer WHERE cluster_id = " + id),
                    "the old intermediate and its key are gone");

            // Discard.
            ClusterReadApiTest.reason(404, "not-found", ui.delete(path + "/waiting"));
            expect(201, ui.post(path + "/rekey", ""));
            expect(204, ui.delete(path + "/waiting"));
            assertTrue(expect(200, ui.get(path)).json().get("waiting").isNull());
            assertEquals(AuditOutcome.OK, find(ui, "issuer.discard").get(0).outcome());

            // A cluster in mode uploaded has no issuer.
            Instant now = Instant.now();
            Cluster uploaded =
                    ui.bean(ClusterRepository.class)
                            .insert(
                                    Cluster.builder()
                                            .name("b")
                                            .mode(ClusterMode.UPLOADED)
                                            .nodes(NODES)
                                            .serverCa(SERVER_CA_PEM)
                                            .serverIdentity("spiffe://example.org/node/*")
                                            .createdAt(now)
                                            .updatedAt(now)
                                            .build());
            ClusterReadApiTest.reason(
                    409, "state", ui.get("/api/clusters/" + uploaded.id() + "/issuer"));
        }
    }

    @Test
    void onlyTheCreatorChangesOrRemovesAPendingCluster() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            RunningUi.Browser carol = ClusterFixture.user(ui, "carol");
            ui.admins().grant(ClusterFixture.id(carol));
            long id = pending(ui, "prod");
            String path = "/api/clusters/" + id;
            String change =
                    issuedBody("prod-eu", List.of("127.0.0.1:2"), SERVER_CA_PEM, "eu.example.org");

            ClusterReadApiTest.reason(409, "cluster-pending", carol.put(path, change));
            ClusterReadApiTest.reason(
                    409, "cluster-pending", carol.post(path + "/issuer/rekey", ""));
            ClusterReadApiTest.reason(409, "cluster-pending", carol.delete(path));

            JsonNode changed = expect(200, ui.put(path, change)).json();
            assertEquals("prod-eu", changed.get("name").asString());
            assertEquals("pending", changed.get("state").asString());
            assertEquals(
                    "spiffe://eu.example.org/node/*", changed.get("serverIdentity").asString());
            assertTrue(
                    expect(200, ui.get(path + "/issuer"))
                            .json()
                            .get("waiting")
                            .get("command")
                            .asString()
                            .endsWith("--name=ratchet-ui-prod-eu --domain=eu.example.org"));
            assertEquals(AuditOutcome.OK, find(ui, "cluster.update").get(0).outcome());

            // No uploaded certificate on a cluster that issues them.
            ClusterReadApiTest.reason(
                    400,
                    "invalid",
                    ui.put(path + "/certificate", ClusterFixture.pemBody("x", "y")));

            expect(204, ui.delete(path));
            assertEquals(
                    0, count(ui, "SELECT COUNT(*) FROM cluster_issuer"), "its issuer went with it");
            assertEquals(AuditOutcome.OK, find(ui, "cluster.delete").get(0).outcome());

            // Setup's step 10 does not take mode issued yet; the creator's gone pending cluster is
            // any admin's.
            long orphan = pending(ui, "orphan");
            exec(ui, "UPDATE cluster SET created_by = NULL WHERE id = " + orphan);
            expect(200, carol.get("/api/clusters/" + orphan + "/issuer"));
            expect(204, carol.delete("/api/clusters/" + orphan));
        }
    }

    /** Adds a pending cluster as the default browser. */
    static long pending(RunningUi ui, String name) {
        return expect(
                        201,
                        ui.post(
                                "/api/clusters",
                                issuedBody(name, NODES, SERVER_CA_PEM, "example.org")))
                .json()
                .get("cluster")
                .get("id")
                .asLong();
    }

    /** The waiting key's public key, from its CSR. */
    static PublicKey waitingKey(RunningUi ui, long id) {
        return TestIssuerChains.csrKey(
                expect(200, ui.get("/api/clusters/" + id + "/issuer"))
                        .json()
                        .get("waiting")
                        .get("csr")
                        .asString());
    }

    static String chain(String pem) {
        return "{\"chain\":" + json(pem) + "}";
    }

    static List<AuditEvent> find(RunningUi ui, String action) {
        return ui.bean(AuditService.class).find(AuditQuery.builder().action(action).build());
    }

    static long count(RunningUi ui, String sql) {
        return ui.bean(Database.class).jdbc().sql(sql).query(Long.class).single();
    }

    static void exec(RunningUi ui, String sql) {
        ui.bean(Database.class).jdbc().sql(sql).update();
    }
}
