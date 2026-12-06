package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.client.admin.TopicOptions;
import com.ratchetrelay.client.messaging.Message;
import com.ratchetrelay.client.messaging.MessageId;
import com.ratchetrelay.client.messaging.Session;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.config.Database;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The cluster API's reads against a real server ({@link LocalRrd}, one per test): as the full admin
 * (root, {@code *:all}), as a topic admin, a publisher and a monitor-only certificate (the peer,
 * whose rules change during the test), and a right revoked mid-session. Skipped, with a message,
 * when {@code rrd} and {@code rr_certgen} are not built.
 */
public class ClusterReadIT {

    private static final String PEER = LocalRrd.PEER_ID;
    private static final String VALUE = "an order for Ann\nline two";

    @TempDir Path temp;

    private LocalRrd rrd;

    @BeforeEach
    void startServer() throws Exception {
        Assumptions.assumeTrue(
                LocalRrd.isAvailable(),
                "rrd and rr_certgen are not built: set -Dratchet.server to a "
                        + "built server repository (ClusterReadIT skipped)");
        rrd = LocalRrd.start();
    }

    @AfterEach
    void stopServer() throws Exception {
        if (rrd != null) {
            rrd.close();
        }
    }

    @Test
    void readsAsTheFullAdmin() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long id = ClusterFixture.setUpThroughFirstCluster(ui, rrd);
            topicsWithAMessage();
            String path = "/api/clusters/" + id;
            int setupRows = auditRows(ui, id);

            JsonNode nodes = expect(200, ui.get(path + "/nodes")).json().get("nodes");
            assertEquals(1, nodes.size());
            JsonNode node = nodes.get(0);
            assertTrue(node.get("answering").asBoolean());
            assertTrue(node.get("voting").asBoolean());
            JsonNode health = expect(200, ui.get(path + "/health")).json();
            assertEquals(1, health.get("nodes").size());
            JsonNode own =
                    expect(200, ui.get(path + "/nodes/" + node.get("id").asInt() + "/health"))
                            .json();
            assertEquals(
                    health.get("nodes").get(0).get("health").asString(),
                    own.get("state").asString());
            assertEquals(404, ui.get(path + "/nodes/999/health").status());

            JsonNode groups = expect(200, ui.get(path + "/groups")).json().get("groups");
            assertTrue(groups.get(0).get("cluster").asBoolean(), "the cluster group first");
            assertTrue(groups.get(1).get("default").asBoolean());
            JsonNode settings = expect(200, ui.get(path + "/settings")).json();
            assertTrue(settings.get("maxFrameBytes").asLong() > 0);
            assertTrue(settings.get("minVoters").asInt() > 0);

            JsonNode topics = expect(200, ui.get(path + "/topics")).json().get("topics");
            assertEquals(2, topics.size());

            for (JsonNode t : topics) {
                assertTrue(t.get("can").get("admin").asBoolean());
                assertTrue(t.get("can").get("publish").asBoolean());
            }

            JsonNode orders = expect(200, ui.get(path + "/topics/orders.eu")).json();
            assertEquals(1, orders.get("messageCount").asLong());
            assertEquals("default", orders.get("group").asString());
            assertEquals(404, ui.get(path + "/topics/nothing").status());
            JsonNode sample = expect(200, ui.get(path + "/topics/orders.eu/sample")).json();
            assertEquals(VALUE, sample.get("text").asString());
            assertEquals(VALUE.length(), sample.get("valueSize").asLong());
            assertEquals(204, ui.get(path + "/topics/billing/sample").status());

            JsonNode acls = expect(200, ui.get(path + "/acls")).json();
            assertEquals("all", acls.get("view").asString());
            assertEquals(LocalRrd.CLIENT_ID, acls.get("rules").get(0).get("principal").asString());
            assertEquals(
                    1,
                    expect(200, ui.get(path + "/topics/orders.eu/acls")).json().get("rules").size(),
                    "the *:all rule");
            JsonNode can = expect(200, ui.get(path + "/me")).json().get("can");
            assertTrue(can.get("membership").asBoolean());
            assertEquals("all", can.get("acls").asString());

            assertFalse(ui.logText().contains("an order for Ann"), "a value is never logged");
            assertEquals(setupRows, auditRows(ui, id), "views are not audited");
        }
    }

    @Test
    void readsAsATopicAdminAPublisherAndAMonitor() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long id = ClusterFixture.setUpThroughFirstCluster(ui, rrd);
            topicsWithAMessage();
            String path = "/api/clusters/" + id;
            ClusterFixture.grant(rrd, PEER, "orders.*", AclAction.ADMIN, AclAction.CONSUME);
            RunningUi.Browser peer = ClusterFixture.user(ui, "peer");
            expect(
                    201,
                    peer.put(
                            path + "/certificate",
                            ClusterFixture.pemBody(
                                    ClusterFixture.read(rrd, "client/peer.crt"),
                                    ClusterFixture.read(rrd, "client/peer.key"))));

            // A topic admin with consume on orders.*.
            JsonNode can = expect(200, peer.get(path + "/me")).json().get("can");
            assertEquals("scoped", can.get("acls").asString());
            assertFalse(can.get("nodes").asBoolean());
            JsonNode topics = expect(200, peer.get(path + "/topics")).json().get("topics");
            assertEquals(1, topics.size(), "the server shows only topics the peer has a right on");
            assertEquals("orders.eu", topics.get(0).get("name").asString());
            assertTrue(topics.get(0).get("can").get("admin").asBoolean());
            assertFalse(topics.get(0).get("can").get("publish").asBoolean());
            assertEquals(
                    404, peer.get(path + "/topics/billing").status(), "not visible: not found");
            assertEquals(
                    VALUE,
                    expect(200, peer.get(path + "/topics/orders.eu/sample"))
                            .json()
                            .get("text")
                            .asString());
            JsonNode acls = expect(200, peer.get(path + "/acls")).json();
            assertEquals("scoped", acls.get("view").asString());
            assertEquals(1, acls.get("rules").size(), "its own rule, not the *:all rule");
            JsonNode denied = peer.get(path + "/nodes").json();
            assertEquals("denied", denied.get("reason").asString());
            assertEquals("DENIED", denied.get("code").asString());
            assertFalse(denied.get("rightsChanged").asBoolean(), "nothing changed");

            // A publisher: the sample is denied, and the refresh sees the change.
            ClusterFixture.revoke(rrd, PEER, "orders.*", AclAction.ADMIN, AclAction.CONSUME);
            ClusterFixture.grant(rrd, PEER, "orders.*", AclAction.PUBLISH);
            JsonNode noSample = peer.get(path + "/topics/orders.eu/sample").json();
            assertEquals(403, noSample.get("status").asInt());
            assertTrue(noSample.get("rightsChanged").asBoolean(), "consume and admin are gone");
            can = expect(200, peer.get(path + "/me")).json().get("can");
            assertEquals("own", can.get("acls").asString());
            assertEquals("orders.*", can.get("publish").get(0).asString());
            JsonNode topic = expect(200, peer.get(path + "/topics/orders.eu")).json();
            assertTrue(topic.get("can").get("publish").asBoolean());
            assertFalse(topic.get("can").get("consume").asBoolean());

            // Monitor on *: the cluster reads; then it is revoked mid-session.
            ClusterFixture.grant(rrd, PEER, "*", AclAction.MONITOR);
            expect(200, peer.get(path + "/me?refresh=true"));
            expect(200, peer.get(path + "/nodes"));
            expect(200, peer.get(path + "/health"));
            expect(200, peer.get(path + "/groups"));
            expect(200, peer.get(path + "/settings"));
            ClusterFixture.revoke(rrd, PEER, "*", AclAction.MONITOR);
            JsonNode revoked = peer.get(path + "/settings").json();
            assertEquals("denied", revoked.get("reason").asString());
            assertTrue(revoked.get("rightsChanged").asBoolean());
            assertFalse(
                    expect(200, peer.get(path + "/me")).json().get("can").get("nodes").asBoolean(),
                    "the cache holds the refreshed rights");
        }
    }

    private static int auditRows(RunningUi ui, long clusterId) {
        return ui.bean(Database.class)
                .jdbc()
                .sql("SELECT COUNT(*) FROM audit_event WHERE cluster_id = :c")
                .param("c", clusterId)
                .query(Integer.class)
                .single();
    }

    /** Topics orders.eu (one message) and billing (none), made as the server's admin. */
    private void topicsWithAMessage() {
        try (RatchetClient admin =
                RatchetClient.builder()
                        .node(rrd.address().toString())
                        .tls(rrd.clientTls())
                        .build()) {
            admin.admin().topics().create("orders.eu", TopicOptions.defaults());
            admin.admin().topics().create("billing", TopicOptions.defaults());

            try (Session s = admin.openSession()) {
                s.begin();
                s.publish(
                        "orders.eu",
                        Message.of(MessageId.random(), VALUE.getBytes(StandardCharsets.UTF_8)));
                s.commit();
            }
        }
    }
}
