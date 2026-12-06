package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.service.AuditService;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * Rights revoked while signed in, end to end against a real server ({@link LocalRrd}, one per test;
 * u4.md section 9): the rule is revoked through the SDK, the next call is a 403 with {@code
 * rightsChanged: true} and audited {@code denied}, {@code /me} no longer shows the right, {@code
 * /api/pending} marks the cluster until {@code /me} answers, the recheck at unlock finds a loss
 * too, and a revoked admin on {@code *} loses {@code ADMIN} at the next request, without an unlock.
 * Skipped, with a message, when {@code rrd} and {@code rr_certgen} are not built.
 */
public class RevokedRightsIT {

    private static final String PEER = LocalRrd.PEER_ID;
    private static final String UNLOCK =
            "{\"method\":\"passphrase\",\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}";

    @TempDir Path temp;

    private LocalRrd rrd;

    @BeforeEach
    void startServer() throws Exception {
        Assumptions.assumeTrue(
                LocalRrd.isAvailable(),
                "rrd and rr_certgen are not built: set -Dratchet.server to a "
                        + "built server repository (RevokedRightsIT skipped)");
        rrd = LocalRrd.start();
    }

    @AfterEach
    void stopServer() throws Exception {
        if (rrd != null) {
            rrd.close();
        }
    }

    @Test
    void aRevokedPublishShowsInTheProblemMeAndPending() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long id = ClusterFixture.setUpThroughFirstCluster(ui, rrd);
            String path = "/api/clusters/" + id;
            expect(201, ui.post(path + "/topics", "{\"name\":\"orders.eu\"}"));
            ClusterFixture.grant(rrd, PEER, "orders.*", AclAction.PUBLISH);
            RunningUi.Browser peer = peerWithCertificate(ui, path);
            JsonNode me = expect(200, peer.get(path + "/me")).json();
            assertEquals("orders.*", me.get("publish").get(0).asString());
            expect(201, peer.post(path + "/topics/orders.eu/messages", "{\"value\":\"x\"}"));
            assertEquals(0, marks(peer).size());

            // Revoked through the SDK: the next call says so.
            ClusterFixture.revoke(rrd, PEER, "orders.*", AclAction.PUBLISH);
            JsonNode denied =
                    peer.post(path + "/topics/orders.eu/messages", "{\"value\":\"x\"}").json();
            assertEquals(403, denied.get("status").asInt(), denied.toString());
            assertEquals("denied", denied.get("reason").asString());
            assertTrue(denied.get("rightsChanged").asBoolean());
            assertEquals(
                    1,
                    ui.bean(AuditService.class)
                            .find(
                                    AuditQuery.builder()
                                            .clusterId(id)
                                            .action("message.publish")
                                            .outcome(AuditOutcome.DENIED)
                                            .build())
                            .size(),
                    "the write is audited denied");

            JsonNode pending = expect(200, peer.get("/api/pending")).json();
            JsonNode marks = pending.get("rightsChanged");
            assertEquals(1, marks.size(), pending.toString());
            assertEquals(id, marks.get(0).get("clusterId").asLong());
            assertNull(pending.get("registrations"), "the peer is no UI admin");
            assertEquals(0, marks(ui.browser()).size(), "root's session has no mark");

            me = expect(200, peer.get(path + "/me")).json();
            assertTrue(me.get("publish").isEmpty(), "/me without the right");
            assertTrue(me.get("can").get("publish").isEmpty());
            assertEquals(0, marks(peer).size(), "cleared by /me");

            // A loss found by the recheck at unlock, while the browser was elsewhere.
            ClusterFixture.grant(rrd, PEER, "orders.*", AclAction.CONSUME);
            expect(200, peer.get(path + "/me?refresh=true"));
            ClusterFixture.revoke(rrd, PEER, "orders.*", AclAction.CONSUME);
            expect(204, peer.post("/api/session/lock", ""));
            expect(200, peer.post("/api/session/unlock", UNLOCK));
            assertEquals(1, marks(peer).size(), "found at the recheck");
            assertTrue(
                    expect(200, peer.get(path + "/me")).json().get("consume").isEmpty(),
                    "the recheck filled the cache");
            assertEquals(0, marks(peer).size());
        }
    }

    @Test
    void aRevokedAdminOnEverythingLosesAdminAtTheNextRequest() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long id = ClusterFixture.setUpThroughFirstCluster(ui, rrd);
            String path = "/api/clusters/" + id;
            // The peer, not root: root's certificate is the test server's bootstrap
            // admin_principal, which the server lets through whatever the rules say.
            ClusterFixture.grant(rrd, PEER, "*", AclAction.ADMIN);
            RunningUi.Browser peer = peerWithCertificate(ui, path);
            assertTrue(expect(200, peer.get(path + "/me")).json().get("admin").asBoolean());
            expect(200, peer.get("/api/admin/settings"));
            assertTrue(expect(200, peer.get("/api/pending")).json().has("registrations"));

            ClusterFixture.revoke(rrd, PEER, "*", AclAction.ADMIN);
            RunningUi.Reply create = peer.post(path + "/topics", "{\"name\":\"orders.eu\"}");
            assertEquals(403, create.status(), create.body());
            JsonNode denied = create.json();
            assertEquals("denied", denied.get("reason").asString(), create.body());
            assertTrue(denied.get("rightsChanged").asBoolean());

            assertEquals(
                    403,
                    peer.get("/api/admin/settings").status(),
                    "ADMIN gone at the next request, no unlock needed");
            assertFalse(expect(200, peer.get("/api/session")).json().get("admin").asBoolean());
            JsonNode pending = expect(200, peer.get("/api/pending")).json();
            assertNull(pending.get("registrations"), "no longer a UI admin");
            assertEquals(1, pending.get("rightsChanged").size());
            JsonNode me = expect(200, peer.get(path + "/me")).json();
            assertFalse(me.get("admin").asBoolean());
            assertEquals("own", me.get("can").get("acls").asString());
            expect(200, ui.get("/api/admin/settings"));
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

    private static JsonNode marks(RunningUi.Browser browser) {
        return expect(200, browser.get("/api/pending")).json().get("rightsChanged");
    }
}
