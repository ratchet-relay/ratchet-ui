package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.ratchetrelay.test.LocalCluster;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.config.Database;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * Membership, leader transfer and cluster settings through the UI against clustered servers ({@link
 * LocalCluster}: three nodes founded in the test, a fourth started forming): add, promote, remove,
 * a removed node refused, a leader moved to a named node and to any, a setting set, and a wait that
 * runs out answering 202. Skipped, with a message, when {@code rrd} and {@code rr_certgen} are not
 * built.
 */
public class ClusterMembershipIT {

    private static final Duration WAIT = Duration.ofSeconds(60);

    @TempDir Path temp;

    private LocalCluster cluster;
    private LocalRrd fourth;

    @BeforeEach
    void startCluster() throws Exception {
        Assumptions.assumeTrue(
                LocalRrd.isAvailable(),
                "rrd and rr_certgen are not built: set -Dratchet.server to a "
                        + "built server repository (ClusterMembershipIT skipped)");
        cluster = LocalCluster.startForming(3);
        cluster.founder().build().found(WAIT);
        fourth = cluster.startNode();
    }

    @AfterEach
    void stopCluster() throws Exception {
        if (cluster != null) {
            cluster.close();
        }
    }

    @Test
    void membershipLeaderTransferAndSettings() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long id =
                    ClusterFixture.setUpThroughFirstCluster(
                            ui, cluster, cluster.nodes().subList(0, 3));
            String path = "/api/clusters/" + id;
            String address = fourth.address().toString();

            JsonNode added =
                    expect(
                                    201,
                                    retrying(() ->
                                            ui.post(
                                                    path + "/nodes",
                                                    "{\"address\":\"" + address + "\"}")))
                            .json();
            assertEquals(address, added.get("address").asString());
            assertFalse(added.get("seed").asBoolean(), "the cluster entry was not changed");
            int newId = added.get("id").asInt();

            // A new node catches up first (NOT_CAUGHT_UP, 503 retry); the leader may promote it
            // by itself meanwhile.
            JsonNode promoted =
                    expect(200, retrying(() -> ui.post(path + "/nodes/" + newId + "/promote", "")))
                            .json();
            assertTrue(promoted.get("voting").asBoolean(), promoted.toString());

            // Leader transfer: to a named voter of the first three, then to any.
            JsonNode group = clusterGroup(ui, path);
            int leader = group.get("leader").asInt();
            int to = -1;

            for (JsonNode v : group.get("voters")) {
                if (v.asInt() != leader && v.asInt() != newId) {
                    to = v.asInt();
                    break;
                }
            }

            int target = to;
            JsonNode moved =
                    expect(
                                    200,
                                    retrying(() ->
                                            ui.post(
                                                    path + "/groups/cluster/leader",
                                                    "{\"to\":" + target + "}")))
                            .json();
            assertEquals(target, moved.get("leader").asInt());
            assertEquals(target, clusterGroup(ui, path).get("leader").asInt());
            assertTrue(
                    expect(200, retrying(() -> ui.post(path + "/groups/cluster/leader", "{}")))
                                    .json()
                                    .get("leader")
                                    .asInt()
                            > 0);

            // Remove it; taken back as it is, it would never link up: refused.
            JsonNode removed =
                    expect(200, retrying(() -> ui.delete(path + "/nodes/" + newId))).json();
            assertTrue(removed.get("done").asBoolean());
            assertFalse(removed.get("seed").asBoolean());
            assertEquals(3, expect(200, ui.get(path + "/nodes")).json().get("nodes").size());
            JsonNode holds = ui.post(path + "/nodes", "{\"address\":\"" + address + "\"}").json();
            assertEquals(
                    "node-holds-member-list", holds.get("reason").asString(), holds.toString());
            assertEquals(address, holds.get("node").asString());

            // A setting.
            JsonNode set =
                    expect(
                                    200,
                                    retrying(() ->
                                            ui.put(path + "/settings/min-voters", "{\"value\":2}")))
                            .json();
            assertTrue(set.has("restartRequired"));
            assertEquals(
                    2, expect(200, ui.get(path + "/settings")).json().get("minVoters").asInt());
            assertEquals(
                    "invalid",
                    ui.put(path + "/settings/min-voters", "{\"value\":1}")
                            .json()
                            .get("reason")
                            .asString(),
                    "below the server's floor: refused before any call");

            List<String> actions = auditActions(ui, id);
            assertTrue(actions.contains("node.add ok"), actions.toString());
            assertTrue(actions.contains("node.promote ok"), actions.toString());
            assertTrue(actions.contains("group.transfer-leader ok"), actions.toString());
            assertTrue(actions.contains("node.remove ok"), actions.toString());
            assertTrue(actions.contains("node.add failed"), actions.toString());
            assertTrue(actions.contains("cluster-setting.set ok"), actions.toString());
        }
    }

    @Test
    void aWaitThatRunsOutAnswers202() throws Exception {
        try (RunningUi ui =
                RunningUi.start(
                        temp.resolve("data"), Map.of("ratchet.ui.cluster.change-wait", "1ms"))) {
            long id =
                    ClusterFixture.setUpThroughFirstCluster(
                            ui, cluster, cluster.nodes().subList(0, 3));
            String path = "/api/clusters/" + id;
            String address = fourth.address().toString();

            RunningUi.Reply pending =
                    retrying(() ->
                            ui.post(
                                    path + "/nodes",
                                    "{\"address\":\"" + address + "\",\"waitFor\":\"VOTER\"}"));
            assertEquals(202, pending.status(), pending.body());
            assertEquals("{\"done\":false}", pending.body());
            assertEquals("node.add pending", auditActions(ui, id).getLast());

            // The change goes on: the node joins and, caught up, votes.
            long deadline = System.nanoTime() + WAIT.toNanos();

            for (; ; ) {
                JsonNode nodes = expect(200, ui.get(path + "/nodes")).json().get("nodes");
                boolean votes = false;

                for (JsonNode n : nodes) {
                    if (n.get("address").asString().equals(address)) {
                        votes = n.get("voting").asBoolean();
                    }
                }

                if (votes) {
                    break;
                }

                if (System.nanoTime() > deadline) {
                    fail("the node never became a voter: " + nodes + "\n" + cluster.logs());
                }

                Thread.sleep(100);
            }
        }
    }

    private static JsonNode clusterGroup(RunningUi ui, String path) {
        for (JsonNode g : expect(200, ui.get(path + "/groups")).json().get("groups")) {
            if (g.get("cluster").asBoolean()) {
                return g;
            }
        }

        throw new AssertionError("no cluster group");
    }

    /** Sends again while the cluster says retry (503), as the browser would, up to a minute. */
    private RunningUi.Reply retrying(Supplier<RunningUi.Reply> send) {
        long deadline = System.nanoTime() + WAIT.toNanos();

        for (; ; ) {
            RunningUi.Reply r = send.get();

            if (r.status() != 503 || System.nanoTime() > deadline) {
                return r;
            }

            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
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
}
