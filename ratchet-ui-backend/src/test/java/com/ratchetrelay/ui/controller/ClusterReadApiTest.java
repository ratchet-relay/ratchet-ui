package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.exception.ConnectionException;
import com.ratchetrelay.client.exception.ErrorCode;
import com.ratchetrelay.client.exception.RejectedException;
import com.ratchetrelay.client.exception.ServerException;
import com.ratchetrelay.client.exception.StaleVersionException;
import com.ratchetrelay.client.exception.TlsException;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.FakeCluster;
import com.ratchetrelay.ui.FakeClusterSource;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.UnlockedKeys;
import com.ratchetrelay.ui.crypto.PrivateKeySeal;
import com.ratchetrelay.ui.exception.ClusterErrorsTest;
import com.ratchetrelay.ui.exception.RefusedException.Reason;
import com.ratchetrelay.ui.model.acl.AclRuleEntry;
import com.ratchetrelay.ui.model.certificate.CertificateInfo;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.node.ClusterSettingValues;
import com.ratchetrelay.ui.model.node.DataGroup;
import com.ratchetrelay.ui.model.node.Node;
import com.ratchetrelay.ui.model.node.NodeHealthStatus;
import com.ratchetrelay.ui.model.topic.Topic;
import com.ratchetrelay.ui.model.topic.TopicSample;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The cluster API's reads through the whole app on SQLite, with a {@link FakeCluster} in place of
 * the SDK: every path, the refusals before a call, every server code and SDK exception mapped
 * through a real path, the refresh after a {@code DENIED}, and no audit row and no message value
 * where it must not be. The reads against a real server are in {@code ClusterReadIT}.
 */
public class ClusterReadApiTest {

    static final String ANN = "spiffe://example.org/user/ann";
    private static final TestCertificates.Made CERT = TestCertificates.ec(ANN).signedByCa().make();
    private static final String CA = TestCertificates.pem(List.of(CERT.chain().get(1)));
    static final String MARKER = "sdk-message-marker";
    static final String VALUE = "VALUE-MARKER: an order for ännä\twith a tab";

    @TempDir Path temp;

    static AclRuleEntry rule(String principal, String topic, String... actions) {
        return new AclRuleEntry(principal, topic, List.of(actions));
    }

    @Test
    void everyReadPath() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            long id = clusterWithCertificate(ui, root, "prod", Instant.now().plusSeconds(3600));
            FakeCluster fake = fill(ui);
            String path = "/api/clusters/" + id;

            JsonNode nodes = expect(200, ui.get(path + "/nodes")).json().get("nodes");
            assertEquals(2, nodes.size());
            assertEquals("n1.example:7443", nodes.get(0).get("address").asString());
            assertTrue(nodes.get(0).get("answering").asBoolean());
            assertEquals(1200, nodes.get(0).get("healthReportAgeMs").asLong());
            assertTrue(nodes.get(1).get("healthReportAgeMs").isNull());
            assertTrue(nodes.get(1).get("readOnly").asBoolean());

            JsonNode health = expect(200, ui.get(path + "/health")).json();
            assertEquals("DEGRADED", health.get("worst").asString());
            assertEquals("DEGRADED", health.get("nodes").get(1).get("health").asString());

            JsonNode one = expect(200, ui.get(path + "/nodes/2/health")).json();
            assertEquals("DEGRADED", one.get("state").asString());
            assertEquals("EXTENSION_MISSING", one.get("reasons").get(0).asString());
            reason(404, "not-found", ui.get(path + "/nodes/9/health"));

            JsonNode group = expect(200, ui.get(path + "/groups")).json().get("groups").get(0);
            assertTrue(group.get("default").asBoolean(), "the JSON name is default");
            assertFalse(group.get("cluster").asBoolean());
            assertEquals(1, group.get("leader").asInt());
            assertEquals(2, group.get("members").size());
            assertTrue(group.get("zoneFilter").isNull());

            JsonNode settings = expect(200, ui.get(path + "/settings")).json();
            assertEquals(1048576, settings.get("maxFrameBytes").asLong());
            assertEquals(3, settings.get("minVoters").asInt());

            JsonNode topics = expect(200, ui.get(path + "/topics")).json().get("topics");
            assertEquals(3, topics.size());
            JsonNode orders = topics.get(0);
            assertEquals("orders.eu", orders.get("name").asString());
            assertEquals(Duration.ofDays(7).toMillis(), orders.get("retentionMs").asLong());
            assertTrue(orders.get("can").get("admin").asBoolean());
            assertFalse(orders.get("can").get("publish").asBoolean());
            assertTrue(orders.get("can").get("consume").asBoolean());
            assertEquals(-1, topics.get(1).get("retentionMs").asLong(), "forever");
            assertTrue(topics.get(1).get("can").get("publish").asBoolean());
            assertTrue(topics.get(2).get("retentionMs").isNull(), "the server's default");
            assertEquals(
                    1,
                    expect(200, ui.get(path + "/topics?pattern=orders.*"))
                            .json()
                            .get("topics")
                            .size());
            reason(400, "invalid", ui.get(path + "/topics?pattern=or*ders"));
            assertEquals(
                    7,
                    expect(200, ui.get(path + "/topics/orders.eu")).json().get("id").asLong(),
                    "a dot in the name is part of it");
            reason(404, "not-found", ui.get(path + "/topics/none"));

            JsonNode sample = expect(200, ui.get(path + "/topics/orders.eu/sample")).json();
            assertEquals(65536, fake.lastBudget());
            assertEquals(VALUE, sample.get("text").asString());
            assertEquals(
                    VALUE,
                    new String(
                            Base64.getDecoder().decode(sample.get("value").asString()),
                            StandardCharsets.UTF_8));
            JsonNode binary =
                    expect(200, ui.get(path + "/topics/audit/sample?budgetBytes=100")).json();
            assertEquals(100, fake.lastBudget());
            assertTrue(binary.get("text").isNull(), "not UTF-8 text");
            assertEquals(4, Base64.getDecoder().decode(binary.get("value").asString()).length);
            assertEquals(204, ui.get(path + "/topics/misc/sample").status(), "no message");
            reason(400, "invalid", ui.get(path + "/topics/orders.eu/sample?budgetBytes=0"));
            reason(400, "invalid", ui.get(path + "/topics/orders.eu/sample?budgetBytes=1048577"));

            JsonNode acls = expect(200, ui.get(path + "/acls")).json();
            assertEquals(5, acls.get("version").asLong());
            assertEquals("scoped", acls.get("view").asString());
            assertEquals(4, acls.get("rules").size());
            assertEquals(
                    1,
                    expect(200, ui.get(path + "/acls?principal=spiffe://example.org/bob"))
                            .json()
                            .get("rules")
                            .size());
            reason(400, "invalid", ui.get(path + "/acls?principal="));
            JsonNode forTopic = expect(200, ui.get(path + "/topics/orders.eu/acls")).json();
            assertEquals(3, forTopic.get("rules").size(), "*, orders.* and orders.eu");
            assertEquals(5, forTopic.get("version").asLong());

            JsonNode can = expect(200, ui.get(path + "/me")).json().get("can");
            assertTrue(can.get("nodes").asBoolean());
            assertTrue(can.get("settings").asBoolean());
            assertFalse(can.get("membership").asBoolean());
            assertFalse(can.get("changeSettings").asBoolean());
            assertEquals("scoped", can.get("acls").asString());
            assertEquals("orders.*", can.get("topicAdmin").get(0).asString());

            assertEquals(0, auditRows(ui, id), "views are not audited");
            assertFalse(ui.logText().contains("VALUE-MARKER"), "a message value is never logged");
            assertEquals(1, fake.connects(), "one pooled client for the session");
        }
    }

    @Test
    void refusalsBeforeAnyCallAndEveryMapping() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            long id = clusterWithCertificate(ui, root, "prod", Instant.now().plusSeconds(3600));
            long none = clusterWithCertificate(ui, root, "bare", null);
            long expired = clusterWithCertificate(ui, root, "old", Instant.now().minusSeconds(60));
            FakeCluster fake = fill(ui);
            String path = "/api/clusters/" + id;

            assertEquals(401, ui.freshClient().get(path + "/nodes").status(), "signed out");
            reason(409, "no-certificate", ui.get("/api/clusters/" + none + "/topics"));
            RunningUi.Reply old = ui.get("/api/clusters/" + expired + "/nodes");
            reason(409, "certificate-expired", old);
            assertTrue(old.json().get("detail").asString().contains("/certificate"));
            assertFalse(old.json().get("notAfter").isNull());
            reason(409, "certificate-expired", ui.get("/api/clusters/" + expired + "/me"));
            expect(204, ui.post("/api/session/lock", ""));
            reason(423, "locked", ui.get(path + "/groups"));
            unlock(ui);

            Map<Reason, Integer> status = new EnumMap<>(Reason.class);
            status.put(Reason.DENIED, 403);
            status.put(Reason.NOT_FOUND, 404);
            status.put(Reason.STALE_VERSION, 409);
            status.put(Reason.CONFLICT, 409);
            status.put(Reason.RETRY, 503);
            status.put(Reason.INVALID, 400);
            status.put(Reason.SERVER_ERROR, 502);

            for (Map.Entry<ErrorCode, Reason> e : ClusterErrorsTest.expected().entrySet()) {
                fake.fail("nodes", new ServerException(e.getKey(), 1, MARKER));
                RunningUi.Reply r = ui.get(path + "/nodes");
                JsonNode p = reason(status.get(e.getValue()), e.getValue().id(), r);
                assertEquals(e.getKey().name(), p.get("code").asString());
                assertEquals(e.getValue() == Reason.RETRY, p.get("retryable").asBoolean());
                assertEquals(e.getValue() == Reason.RETRY ? "1" : null, r.retryAfter());
                assertEquals(
                        e.getValue() == Reason.DENIED, p.has("rightsChanged"), e.getKey().name());
                assertFalse(r.body().contains(MARKER), "never the SDK's message");
            }

            fake.fail("settings", new StaleVersionException(MARKER));
            reason(409, "stale-version", ui.get(path + "/settings"));
            fake.fail("topics", new ConnectionException(MARKER));
            JsonNode down = reason(502, "connection-failed", ui.get(path + "/topics"));
            assertTrue(down.get("retryable").asBoolean());
            fake.fail("health", new TlsException(MARKER));
            assertFalse(
                    reason(422, "tls-refused", ui.get(path + "/health"))
                            .get("retryable")
                            .asBoolean());
            fake.fail("sample", new RejectedException("protobuf", 3, "no schema", MARKER));
            JsonNode rejected = reason(422, "rejected", ui.get(path + "/topics/orders.eu/sample"));
            assertEquals("protobuf", rejected.get("extension").asString());
            assertEquals(3, rejected.get("extensionCode").asLong());
            assertTrue(ui.logText().contains(MARKER), "the SDK's message goes to the log");
            assertEquals(0, auditRows(ui, id));
        }
    }

    @Test
    void aDenialRefreshesTheRights() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            long id = clusterWithCertificate(ui, root, "prod", Instant.now().plusSeconds(3600));
            FakeCluster fake = fill(ui);
            String path = "/api/clusters/" + id;
            expect(200, ui.get(path + "/me"));
            int lists = fake.aclLists();

            fake.fail("topics", new ServerException(ErrorCode.DENIED, 1, MARKER));
            JsonNode same = reason(403, "denied", ui.get(path + "/topics"));
            assertFalse(same.get("rightsChanged").asBoolean(), "the same rules");
            assertEquals(lists + 1, fake.aclLists(), "one ACL_LIST at once");

            fake.acls(6, List.of(rule(ANN, "orders.*", "consume")));
            fake.fail("topics", new ServerException(ErrorCode.DENIED, 1, MARKER));
            assertTrue(
                    reason(403, "denied", ui.get(path + "/topics"))
                            .get("rightsChanged")
                            .asBoolean());
            JsonNode me = expect(200, ui.get(path + "/me")).json();
            assertTrue(me.get("topicAdmin").isEmpty(), "the cache holds the refreshed rights");
            assertEquals(lists + 2, fake.aclLists());

            // The refresh fails: the browser is told to read /me again.
            fake.fail("groups", new ServerException(ErrorCode.DENIED, 1, MARKER));
            fake.fail("acls", new ConnectionException(MARKER));
            assertTrue(
                    reason(403, "denied", ui.get(path + "/groups"))
                            .get("rightsChanged")
                            .asBoolean());

            // Nothing cached (the recheck at unlock failed): true as well.
            expect(204, ui.post("/api/session/lock", ""));
            fake.fail("acls", new ConnectionException(MARKER));
            unlock(ui);
            fake.fail("nodes", new ServerException(ErrorCode.DENIED, 1, MARKER));
            assertTrue(
                    reason(403, "denied", ui.get(path + "/nodes"))
                            .get("rightsChanged")
                            .asBoolean());
        }
    }

    private RunningUi start() {
        return RunningUi.start(temp.resolve("data"), Map.of(), FakeClusterSource.class);
    }

    static FakeCluster fill(RunningUi ui) {
        FakeCluster fake = ui.bean(FakeCluster.class);
        fake.acls(
                5,
                List.of(
                        rule(ANN, "*", "monitor"),
                        rule(ANN, "orders.*", "admin", "consume"),
                        rule("spiffe://example.org/user/*", "audit", "publish"),
                        rule("spiffe://example.org/bob", "orders.eu", "consume")));
        fake.nodes(
                List.of(
                        Node.builder(1, "n1.example:7443")
                                .voting(true)
                                .answering(true)
                                .health(new NodeHealthStatus("OK", List.of(), 0))
                                .healthReportAge(Duration.ofMillis(1200))
                                .build(),
                        Node.builder(2, "n2.example:7443")
                                .readOnly(true)
                                .health(
                                        new NodeHealthStatus(
                                                "DEGRADED", List.of("EXTENSION_MISSING"), 0))
                                .build()),
                Map.of(
                        "n2.example:7443",
                        new NodeHealthStatus("DEGRADED", List.of("EXTENSION_MISSING"), 0)));
        fake.groups(
                List.of(
                        DataGroup.builder("default")
                                .defaultGroup(true)
                                .leader(1)
                                .members(List.of(1, 2))
                                .voters(List.of(1))
                                .learners(List.of(2))
                                .topicCount(3)
                                .build()));
        fake.settings(new ClusterSettingValues(1048576, 64, 3, 16));
        Instant at = Instant.parse("2026-12-05T10:00:00Z");
        fake.topic(
                Topic.builder("orders.eu", 7, "default")
                        .retention(Duration.ofDays(7))
                        .messageCount(12)
                        .settingsVersion(3)
                        .build(),
                TopicSample.builder(11, at, "0f0e")
                        .valueSize(VALUE.getBytes(StandardCharsets.UTF_8).length)
                        .value(VALUE.getBytes(StandardCharsets.UTF_8))
                        .build());
        fake.topic(
                Topic.builder("audit", 8, "default").retainForever().build(),
                TopicSample.builder(1, at, "0a0b")
                        .valueSize(4)
                        .value(new byte[] {0, 1, 2, (byte) 0xff})
                        .build());
        fake.topic(Topic.builder("misc", 9, "default").build(), null);
        return fake;
    }

    /**
     * A cluster, and for root a certificate on it with a key sealed as an upload seals it.
     *
     * @param notAfter the stored not-after, or null for no certificate
     */
    static long clusterWithCertificate(RunningUi ui, long root, String name, Instant notAfter) {
        Instant now = Instant.now();
        Cluster cluster =
                ui.bean(ClusterRepository.class)
                        .insert(
                                Cluster.builder()
                                        .name(name)
                                        .mode(ClusterMode.UPLOADED)
                                        .nodes(List.of("n1.example:7443"))
                                        .serverCa(CA)
                                        .serverIdentity("spiffe://example.org/node/*")
                                        .createdAt(now)
                                        .updatedAt(now)
                                        .build());

        if (notAfter == null) {
            return cluster.id();
        }

        String session = ui.browser().cookie("JSESSIONID");
        byte[] dataKey = ui.bean(UnlockedKeys.class).dataKey(session, root).orElseThrow();
        String sealed = ui.bean(PrivateKeySeal.class).seal(root, cluster.id(), CERT.key(), dataKey);
        ui.bean(UserCertRepository.class)
                .save(
                        UserCertificate.builder(root, cluster.id())
                                .info(
                                        CertificateInfo.builder()
                                                .spiffeId(ANN)
                                                .subject("CN=x")
                                                .issuer("CN=x")
                                                .serialNumber("1")
                                                .notBefore(now.minusSeconds(3600))
                                                .notAfter(notAfter)
                                                .fingerprintSha256("ab".repeat(32))
                                                .chainLength(2)
                                                .keyAlgorithm("EC P-256")
                                                .build())
                                .certificate(CERT.certificatePem())
                                .privateKey(sealed)
                                .adminAll(false)
                                .createdAt(now)
                                .updatedAt(now)
                                .build());
        return cluster.id();
    }

    static void unlock(RunningUi ui) {
        expect(
                200,
                ui.post(
                        "/api/session/unlock",
                        "{\"method\":\"passphrase\",\"passphrase\":\""
                                + RunningUi.PASSPHRASE
                                + "\"}"));
    }

    static int auditRows(RunningUi ui, long clusterId) {
        return ui.bean(Database.class)
                .jdbc()
                .sql("SELECT COUNT(*) FROM audit_event WHERE cluster_id = :c")
                .param("c", clusterId)
                .query(Integer.class)
                .single();
    }

    static JsonNode reason(int status, String reason, RunningUi.Reply reply) {
        assertEquals(status, reply.status(), reply.body());
        JsonNode json = reply.json();
        assertEquals(reason, json.get("reason").asString(), reply.body());
        assertNull(json.get("value"), "no message value in a problem");
        return json;
    }
}
