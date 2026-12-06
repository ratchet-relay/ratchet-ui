package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.client.messaging.Message;
import com.ratchetrelay.client.messaging.MessageId;
import com.ratchetrelay.client.messaging.Session;
import com.ratchetrelay.client.messaging.TransactionId;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.config.Database;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The cluster API's writes against a real server ({@link LocalRrd}, one per test, with the {@code
 * rr_protobuf} extension when it is built): topics as the full admin, publish and prepared
 * transactions, ACL changes as the full admin and as a topic admin, and the peer as publisher and
 * monitor. Skipped, with a message, when {@code rrd} and {@code rr_certgen} are not built.
 */
public class ClusterWriteIT {

    private static final String PEER = LocalRrd.PEER_ID;
    private static final String VALUE = "VALUE-MARKER-IT: an order for Ann";

    @TempDir Path temp;

    private LocalRrd rrd;

    @BeforeEach
    void startServer() throws Exception {
        Assumptions.assumeTrue(
                LocalRrd.isAvailable(),
                "rrd and rr_certgen are not built: set -Dratchet.server to a "
                        + "built server repository (ClusterWriteIT skipped)");
        rrd =
                LocalRrd.isProtobufAvailable()
                        ? LocalRrd.start(LocalRrd.withProtobuf())
                        : LocalRrd.start();
    }

    @AfterEach
    void stopServer() throws Exception {
        if (rrd != null) {
            rrd.close();
        }
    }

    @Test
    void topicsAsTheFullAdmin() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long id = ClusterFixture.setUpThroughFirstCluster(ui, rrd);
            String path = "/api/clusters/" + id + "/topics";

            JsonNode created =
                    expect(
                                    201,
                                    ui.post(
                                            path,
                                            "{\"name\":\"orders.eu\",\"retentionMs\":604800000,"
                                                    + "\"partitions\":1}"))
                            .json();
            assertEquals("orders.eu", created.get("name").asString());
            assertEquals(604800000, created.get("retentionMs").asLong());
            assertTrue(created.get("can").get("admin").asBoolean());
            long version = created.get("settingsVersion").asLong();
            assertEquals(
                    "TOPIC_EXISTS",
                    ui.post(path, "{\"name\":\"orders.eu\"}").json().get("code").asString());
            expect(201, ui.post(path, "{\"name\":\"billing\"}"));
            assertEquals(2, expect(200, ui.get(path)).json().get("topics").size());

            // A shorter retention is a reduction: previewed, guarded, then confirmed.
            String shorter = "{\"settingsVersion\":" + version + ",\"retentionMs\":3600000}";
            JsonNode dry = expect(200, ui.patch(path + "/orders.eu?dryRun=true", shorter)).json();
            assertTrue(dry.get("dryRun").asBoolean());
            assertEquals("RETENTION", dry.get("changed").get(0).asString());
            assertEquals(
                    version,
                    expect(200, ui.get(path + "/orders.eu")).json().get("settingsVersion").asLong(),
                    "a dry run changes nothing");
            assertEquals("RETENTION", dry.get("reductions").get(0).asString(), dry.toString());
            JsonNode guard = ui.patch(path + "/orders.eu", shorter).json();
            assertEquals("confirm-reduction", guard.get("reason").asString(), guard.toString());
            assertEquals(dry.get("reductions"), guard.get("impact").get("reductions"));
            assertEquals(
                    version,
                    expect(200, ui.get(path + "/orders.eu")).json().get("settingsVersion").asLong(),
                    "the guard changes nothing");
            JsonNode altered =
                    expect(
                                    200,
                                    ui.patch(
                                            path + "/orders.eu",
                                            "{\"settingsVersion\":"
                                                    + version
                                                    + ",\"retentionMs\":3600000,"
                                                    + "\"confirmReductions\":true}"))
                            .json();
            assertFalse(altered.get("dryRun").asBoolean());

            JsonNode now = expect(200, ui.get(path + "/orders.eu")).json();
            assertEquals(3600000, now.get("retentionMs").asLong());
            assertTrue(now.get("settingsVersion").asLong() > version);
            JsonNode stale = ui.patch(path + "/orders.eu", shorter).json();
            assertEquals("stale-version", stale.get("reason").asString());
            expect(
                    200,
                    ui.patch(
                            path + "/orders.eu",
                            "{\"settingsVersion\":"
                                    + now.get("settingsVersion").asLong()
                                    + ",\"retentionMs\":-1}"));
            assertEquals(
                    -1,
                    expect(200, ui.get(path + "/orders.eu")).json().get("retentionMs").asLong());

            // Drop: a dry run, then the drop named again.
            JsonNode preview = expect(200, ui.delete(path + "/billing?dryRun=true")).json();
            assertTrue(preview.get("dryRun").asBoolean());
            assertEquals(1, preview.get("partitions").asInt());
            assertEquals(200, ui.get(path + "/billing").status(), "still there");
            assertEquals(400, ui.delete(path + "/billing").status());
            expect(200, ui.delete(path + "/billing?confirm=billing"));
            assertEquals(404, ui.get(path + "/billing").status());
            assertEquals(404, ui.delete(path + "/billing?confirm=billing").status());

            List<String> actions = auditActions(ui, id);
            assertTrue(actions.contains("topic.create ok"), actions.toString());
            assertTrue(actions.contains("topic.create failed"), actions.toString());
            assertTrue(actions.contains("topic.alter ok"), actions.toString());
            assertTrue(actions.contains("topic.drop ok"), actions.toString());
            assertTrue(actions.contains("topic.drop failed"), actions.toString());
        }
    }

    @Test
    void extensions() {
        Assumptions.assumeTrue(
                LocalRrd.isProtobufAvailable(),
                "rr_protobuf is not built (ClusterWriteIT.extensions skipped)");

        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long id = ClusterFixture.setUpThroughFirstCluster(ui, rrd);
            String path = "/api/clusters/" + id + "/topics";
            JsonNode t = expect(201, ui.post(path, "{\"name\":\"typed\"}")).json();
            String enable =
                    "{\"extensionVersion\":"
                            + t.get("extensionVersion").asLong()
                            + ",\"enable\":[\"rr_protobuf\"]}";

            JsonNode dry =
                    expect(200, ui.put(path + "/typed/extensions?dryRun=true", enable)).json();
            assertTrue(dry.get("dryRun").asBoolean());
            assertEquals(1, dry.get("added").asLong());
            assertTrue(
                    expect(200, ui.get(path + "/typed")).json().get("extensions").isEmpty(),
                    "a dry run changes nothing");
            JsonNode done = expect(200, ui.put(path + "/typed/extensions", enable)).json();
            assertEquals(1, done.get("enabledCount").asLong());
            assertEquals(
                    "rr_protobuf",
                    expect(200, ui.get(path + "/typed"))
                            .json()
                            .get("extensions")
                            .get(0)
                            .asString());
            assertEquals(
                    "stale-version",
                    ui.put(path + "/typed/extensions", enable).json().get("reason").asString());
            assertTrue(auditActions(ui, id).contains("topic.extensions ok"));
        }
    }

    @Test
    void publishAndPreparedTransactions() throws Exception {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long id = ClusterFixture.setUpThroughFirstCluster(ui, rrd);
            String path = "/api/clusters/" + id;
            expect(201, ui.post(path + "/topics", "{\"name\":\"orders.eu\"}"));
            expect(201, ui.post(path + "/topics", "{\"name\":\"billing\"}"));
            String messageId = UUID.randomUUID().toString();
            String body = "{\"id\":\"" + messageId + "\",\"value\":\"" + VALUE + "\"}";

            RunningUi.Reply first = ui.post(path + "/topics/orders.eu/messages", body);
            assertEquals("PUBLISHED", expect(201, first).json().get("result").asString());
            assertEquals(messageId, first.json().get("messageId").asString());
            // An id committed before is dropped at the commit, without a word: the count stays.
            RunningUi.Reply again = ui.post(path + "/topics/orders.eu/messages", body);
            assertEquals("PUBLISHED", expect(201, again).json().get("result").asString());
            JsonNode sample = expect(200, ui.get(path + "/topics/orders.eu/sample")).json();
            assertEquals(VALUE, sample.get("text").asString());
            assertEquals(messageId, sample.get("messageId").asString());
            assertEquals(
                    1,
                    expect(200, ui.get(path + "/topics/orders.eu"))
                            .json()
                            .get("messageCount")
                            .asLong());

            // Prepared through the SDK as the server's admin; decided through the UI.
            String committed = prepare("billing", "one");
            String rolledBack = prepare("billing", "two");
            assertEquals(
                    204, ui.post(path + "/transactions/" + committed + "/commit", "").status());
            assertEquals(
                    204, ui.post(path + "/transactions/" + rolledBack + "/rollback", "").status());
            assertEquals(
                    1,
                    expect(200, ui.get(path + "/topics/billing"))
                            .json()
                            .get("messageCount")
                            .asLong(),
                    "the committed one only");
            JsonNode twice = ui.post(path + "/transactions/" + committed + "/rollback", "").json();
            assertTrue(
                    List.of("conflict", "not-found").contains(twice.get("reason").asString()),
                    twice.toString());
            JsonNode unknown =
                    ui.post(path + "/transactions/" + unknownId(committed) + "/commit", "").json();
            assertTrue(
                    List.of("not-found", "invalid").contains(unknown.get("reason").asString()),
                    unknown.toString());

            // The peer publishes on orders.* only.
            ClusterFixture.grant(rrd, PEER, "orders.*", AclAction.PUBLISH);
            RunningUi.Browser peer = peerWithCertificate(ui, path);
            JsonNode topics = expect(200, peer.get(path + "/topics")).json().get("topics");
            assertEquals(1, topics.size(), "the server shows the peer its topics only");
            expect(201, peer.post(path + "/topics/orders.eu/messages", "{\"value\":\"x\"}"));
            JsonNode denied =
                    peer.post(path + "/topics/billing/messages", "{\"value\":\"x\"}").json();
            assertEquals("denied", denied.get("reason").asString());
            assertFalse(denied.get("rightsChanged").asBoolean());
            ClusterFixture.revoke(rrd, PEER, "orders.*", AclAction.PUBLISH);
            ClusterFixture.grant(rrd, PEER, "orders.*", AclAction.CONSUME);
            JsonNode revoked =
                    peer.post(path + "/topics/orders.eu/messages", "{\"value\":\"x\"}").json();
            assertEquals("denied", revoked.get("reason").asString());
            assertTrue(revoked.get("rightsChanged").asBoolean(), "publish is gone");
            assertEquals(
                    "denied",
                    peer.post(path + "/transactions/" + prepare("billing", "three") + "/commit", "")
                            .json()
                            .get("reason")
                            .asString(),
                    "admin on * only");

            List<String> actions = auditActions(ui, id);
            assertTrue(actions.contains("message.publish ok"), actions.toString());
            assertTrue(actions.contains("message.publish denied"), actions.toString());
            assertTrue(actions.contains("transaction.commit ok"), actions.toString());
            assertTrue(actions.contains("transaction.rollback ok"), actions.toString());
            assertTrue(actions.contains("transaction.commit denied"), actions.toString());
            assertFalse(ui.logText().contains("VALUE-MARKER-IT"), "a value is never logged");
            assertFalse(allAudit(ui).contains("VALUE-MARKER-IT"), "nor audited");
        }
    }

    @Test
    void aclChangesAsTheFullAdminAndAsATopicAdmin() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long id = ClusterFixture.setUpThroughFirstCluster(ui, rrd);
            String path = "/api/clusters/" + id;
            String svc = "spiffe://example.org/svc/billing";

            long version = expect(200, ui.get(path + "/acls")).json().get("version").asLong();
            long after =
                    expect(
                                    200,
                                    ui.post(
                                            path + "/acls/changes",
                                            change(version, PEER, "orders.*", "admin", "consume")))
                            .json()
                            .get("version")
                            .asLong();
            assertTrue(after > version);
            assertEquals(
                    "stale-version",
                    ui.post(path + "/acls/changes", change(version, svc, "orders.*", "consume"))
                            .json()
                            .get("reason")
                            .asString());

            // The peer, a topic admin on orders.*: in scope, out of scope, monitor.
            RunningUi.Browser peer = peerWithCertificate(ui, path);
            JsonNode own = expect(200, peer.get(path + "/acls")).json();
            assertEquals("scoped", own.get("view").asString());
            long peerVersion = own.get("version").asLong();
            long scoped =
                    expect(
                                    200,
                                    peer.post(
                                            path + "/acls/changes",
                                            change(peerVersion, svc, "orders.eu.*", "consume")))
                            .json()
                            .get("version")
                            .asLong();
            JsonNode out =
                    peer.post(
                                    path + "/acls/changes",
                                    "{\"version\":"
                                            + scoped
                                            + ",\"grant\":[{\"principal\":\""
                                            + svc
                                            + "\",\"topic\":\"orders.us\",\"actions\":[\"consume\"]},"
                                            + "{\"principal\":\""
                                            + svc
                                            + "\",\"topic\":\"billing\",\"actions\":[\"consume\"]}]}")
                            .json();
            assertEquals("denied", out.get("reason").asString(), out.toString());
            assertEquals(1, out.get("row").asInt(), "the billing row");
            assertEquals("billing", out.get("topic").asString());
            JsonNode monitor =
                    peer.post(path + "/acls/changes", change(scoped, svc, "orders.eu", "monitor"))
                            .json();
            assertEquals("invalid", monitor.get("reason").asString(), monitor.toString());
            assertTrue(monitor.get("detail").asString().contains("monitor counts only on *"));
            JsonNode rules = expect(200, ui.get(path + "/acls?principal=" + svc)).json();
            assertEquals(1, rules.get("rules").size(), "only the change in scope went in");
            assertEquals("orders.eu.*", rules.get("rules").get(0).get("topic").asString());

            // Monitor only: the reads, and every write denied.
            ClusterFixture.revoke(rrd, PEER, "orders.*", AclAction.ADMIN, AclAction.CONSUME);
            ClusterFixture.grant(rrd, PEER, "*", AclAction.MONITOR);
            expect(200, peer.get(path + "/me?refresh=true"));
            expect(200, peer.get(path + "/settings"));
            assertEquals(403, peer.post(path + "/topics", "{\"name\":\"orders.x\"}").status());
            assertEquals(403, peer.put(path + "/settings/min-voters", "{\"value\":3}").status());
            assertEquals(403, peer.post(path + "/groups/cluster/leader", "{}").status());

            List<String> actions = auditActions(ui, id);
            assertTrue(actions.contains("acl.change ok"), actions.toString());
            assertTrue(actions.contains("acl.change denied"), actions.toString());
            assertTrue(actions.contains("acl.change failed"), actions.toString());
            assertTrue(actions.contains("cluster-setting.set denied"), actions.toString());
        }
    }

    private RunningUi.Browser peerWithCertificate(RunningUi ui, String path) {
        RunningUi.Browser peer = ClusterFixture.user(ui, "peer");
        expect(
                201,
                peer.put(
                        path + "/certificate",
                        ClusterFixture.pemBody(
                                ClusterFixture.read(rrd, "client/peer.crt"),
                                ClusterFixture.read(rrd, "client/peer.key"))));
        return peer;
    }

    /** Prepares one message as the server's admin and gives the transaction's id. */
    private String prepare(String topic, String value) {
        try (RatchetClient admin =
                        RatchetClient.builder()
                                .node(rrd.address().toString())
                                .tls(rrd.clientTls())
                                .build();
                Session s = admin.openSession()) {
            s.begin();
            s.publish(
                    topic, Message.of(MessageId.random(), value.getBytes(StandardCharsets.UTF_8)));
            TransactionId id = s.prepare();
            return id.toString();
        }
    }

    /** An id of the same group with another log index: no such prepared transaction. */
    private static String unknownId(String known) {
        char last = known.charAt(known.length() - 1);
        return known.substring(0, known.length() - 1) + (last == 'f' ? 'e' : 'f');
    }

    private static String change(long version, String principal, String topic, String... actions) {
        StringBuilder a = new StringBuilder();

        for (String action : actions) {
            a.append(a.isEmpty() ? "" : ",").append('"').append(action).append('"');
        }

        return "{\"version\":"
                + version
                + ",\"grant\":[{\"principal\":\""
                + principal
                + "\",\"topic\":\""
                + topic
                + "\",\"actions\":["
                + a
                + "]}]}";
    }

    private static List<String> auditActions(RunningUi ui, long clusterId) {
        return ui.bean(Database.class)
                .jdbc()
                .sql(
                        "SELECT action || ' ' || outcome FROM audit_event WHERE cluster_id = :c"
                                + " ORDER BY id")
                .param("c", clusterId)
                .query(String.class)
                .list();
    }

    private static String allAudit(RunningUi ui) {
        StringBuilder out = new StringBuilder();

        for (Map<String, Object> r :
                ui.bean(Database.class)
                        .jdbc()
                        .sql("SELECT * FROM audit_event")
                        .query()
                        .listOfRows()) {
            out.append(r).append('\n');
        }

        return out.toString();
    }
}
