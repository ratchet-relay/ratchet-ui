package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AuditService;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The cluster step on B and the real UI admins against a server ({@link LocalRrd}, one per test):
 * the whole flow from the setup token through the end of setup mode to the first cluster added
 * through {@code POST /api/clusters}, which finishes setup ({@code setup.first-cluster}); refusals
 * save nothing and leave the first cluster waiting; a revoked admin rule takes {@code ADMIN} away
 * at the next unlock. Skipped, with a message, when {@code rrd} is not built.
 */
public class ClusterStepIT {

  private static final String UNLOCK =
      "{\"method\":\"passphrase\",\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}";

  @TempDir Path temp;

  private LocalRrd rrd;

  @BeforeEach
  void startServer() throws Exception {
    Assumptions.assumeTrue(
        LocalRrd.isAvailable(),
        "rrd and rr_certgen are not built: set -Dratchet.server to a "
            + "built server repository (ClusterStepIT skipped)");
    rrd = LocalRrd.start();
  }

  @AfterEach
  void stopServer() throws Exception {
    if (rrd != null) {
      rrd.close();
    }
  }

  @Test
  void theWholeFlowOnB() {
    try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
      long root = ClusterFixture.setUpThroughFirstAccount(ui);
      String token = ui.token();
      ClusterFixture.endSetupMode(ui);
      assertEquals("cluster", ui.get("/api/setup").json().get("mode").asString());

      // No rule yet: the client is admin only through the server's bootstrap admin_principal.
      RunningUi.Reply bootstrap = ui.post("/api/clusters", body("prod", "client"));
      assertEquals(403, bootstrap.status(), bootstrap.body());
      assertEquals("notAdmin", bootstrap.json().get("reason").asString());
      assertTrue(
          bootstrap
              .json()
              .get("detail")
              .asString()
              .contains("rr_acl create-principal --grant='*:all'"));

      ClusterFixture.grant(rrd, LocalRrd.CLIENT_ID, "*", AclAction.values());
      RunningUi.Reply peer = ui.post("/api/clusters", body("prod", "peer"));
      assertEquals(403, peer.status(), peer.body());
      assertEquals("notAdmin", peer.json().get("reason").asString());
      RunningUi.Reply stranger = ui.post("/api/clusters", body("prod", "stranger"));
      assertEquals(422, stranger.status(), stranger.body());
      assertEquals("tlsRefused", stranger.json().get("reason").asString());
      assertEquals(0, ui.bean(ClusterRepository.class).list().size(), "refusals save nothing");
      assertEquals("cluster", ui.get("/api/setup").json().get("mode").asString());
      assertFalse(expect(200, ui.get("/api/session")).json().get("admin").asBoolean());
      assertEquals(403, ui.get("/api/admin/settings").status(), "not an admin yet");

      JsonNode created = expect(201, ui.post("/api/clusters", body("prod", "client"))).json();
      long id = created.get("cluster").get("id").asLong();
      JsonNode status = expect(200, ui.get("/api/setup")).json();
      assertEquals("done", status.get("mode").asString());
      List<AuditEvent> first =
          ui.bean(AuditService.class)
              .find(AuditQuery.builder().action("setup.first-cluster").build());
      assertEquals(1, first.size());
      assertEquals(root, first.get(0).userId().orElseThrow());
      assertEquals(id, first.get(0).clusterId().orElseThrow());

      // Root is an admin, the setup routes and token are closed, and others register.
      JsonNode session = expect(200, ui.get("/api/session")).json();
      assertTrue(session.get("admin").asBoolean(), session.toString());
      expect(200, ui.get("/api/admin/settings"));
      assertTrue(
          expect(200, ui.get("/api/clusters/" + id + "/me")).json().get("admin").asBoolean());
      assertEquals(403, ui.post("/api/setup/finish", "").status(), "setup authority gone");
      assertEquals(
          409,
          ui.freshClient().post("/api/setup/session", "{\"token\":\"" + token + "\"}").status(),
          "the setup token is void");
      RunningUi.Browser ann = ui.freshClient();
      expect(
          201,
          ann.post(
              "/api/auth/register",
              "{\"email\":\"ann@example.com\",\"password\":\"" + ClusterFixture.PASSWORD + "\"}"));
      assertEquals(1, expect(200, ann.get("/api/clusters")).json().size());
    }
  }

  @Test
  void aRestartAfterSetupKeepsTheUsersTheClusterAndTheAdmin() {
    Path data = temp.resolve("data");
    long clusterId;

    try (RunningUi ui = RunningUi.start(data)) {
      clusterId = ClusterFixture.setUpThroughFirstCluster(ui, rrd);
    }

    try (RunningUi ui = RunningUi.start(data)) {
      assertEquals("done", ui.get("/api/setup").json().get("mode").asString());
      expect(
          200,
          ui.post(
              "/api/auth/login",
              "{\"email\":\"root@example.com\",\"password\":\"" + ClusterFixture.PASSWORD + "\"}"));
      expect(200, ui.post("/api/session/unlock", UNLOCK));
      expect(200, ui.get("/api/admin/settings"));
      assertTrue(
          expect(200, ui.get("/api/clusters/" + clusterId + "/me"))
              .json()
              .get("admin")
              .asBoolean());
    }
  }

  @Test
  void aRevokedAdminRuleRemovesAdminAtTheNextUnlock() {
    try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
      long id = ClusterFixture.setUpThroughFirstCluster(ui, rrd);
      expect(200, ui.get("/api/admin/settings"));

      ClusterFixture.revoke(rrd, LocalRrd.CLIENT_ID, "*", AclAction.ADMIN);
      expect(200, ui.get("/api/admin/settings"));
      expect(204, ui.post("/api/session/lock", ""));
      expect(200, ui.post("/api/session/unlock", UNLOCK));

      assertEquals(403, ui.get("/api/admin/settings").status(), "ADMIN gone at the next request");
      assertFalse(expect(200, ui.get("/api/session")).json().get("admin").asBoolean());
      long root = expect(200, ui.get("/api/session")).json().get("id").asLong();
      assertFalse(ui.bean(UserCertRepository.class).find(root, id).orElseThrow().adminAll());
      List<AuditEvent> flipped =
          ui.bean(AuditService.class)
              .find(AuditQuery.builder().action("certificate.admin-changed").build());
      assertEquals(1, flipped.size());
      assertEquals("false", flipped.get(0).details().get("admin-all"));
      JsonNode lost = expect(200, ui.get("/api/banners")).json().get("banners").get(0);
      assertEquals("adminLost", lost.get("kind").asString());
      assertEquals("dropped", lost.get("cause").asString());
      assertEquals(id, lost.get("clusterId").asLong());
      assertEquals(LocalRrd.CLIENT_ID, lost.get("principal").asString());
      assertTrue(lost.get("rightsKnown").asBoolean());
    }
  }

  @Test
  void aFailedRecheckLeavesTheProof() throws Exception {
    try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
      ClusterFixture.setUpThroughFirstCluster(ui, rrd);
      rrd.stop();
      expect(204, ui.post("/api/session/lock", ""));
      Instant start = Instant.now();
      expect(200, ui.post("/api/session/unlock", UNLOCK));
      assertTrue(
          Duration.between(start, Instant.now()).toSeconds() < 15,
          "the unlock waits 10 s at most for the clusters");
      expect(200, ui.get("/api/admin/settings"));
    }
  }

  private String body(String name, String who) {
    return ClusterFixture.clusterBody(rrd, name, who);
  }
}
