package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.config.Database;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * Recovery end to end against a real server ({@link LocalRrd}; u6.md U6b): the recovery account
 * uploads a certificate holding {@code admin} on {@code *} (B), proves admin, and finishes with
 * clearing: the other admin's certificate is gone and its sessions ended; once it proves admin
 * again it sees the recovery banner until it dismisses it. Skipped, with a message, when {@code
 * rrd} and {@code rr_certgen} are not built.
 */
public class RecoveryIT {

  private static final Pattern TOKEN = Pattern.compile("Recovery token: (ratchet_[0-9A-Z]+)");
  private static final String UNLOCK =
      "{\"method\":\"passphrase\",\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}";

  @TempDir Path temp;

  private LocalRrd rrd;

  @BeforeEach
  void startServer() throws Exception {
    Assumptions.assumeTrue(
        LocalRrd.isAvailable(),
        "rrd and rr_certgen are not built: set -Dratchet.server to a "
            + "built server repository (RecoveryIT skipped)");
    rrd = LocalRrd.start();
  }

  @AfterEach
  void stopServer() throws Exception {
    if (rrd != null) {
      rrd.close();
    }
  }

  @Test
  void theRecoveryAccountProvesAdminAndClearsTheOthers() {
    Path data = temp.resolve("data");
    long clusterId;
    long root;

    // A finished install: root, the first account, is a UI admin through the client certificate.
    try (RunningUi ui = RunningUi.start(data)) {
      clusterId = ClusterFixture.setUpThroughFirstCluster(ui, rrd);
      root = ClusterFixture.id(ui.browser());
      assertTrue(
          expect(200, ui.get("/api/clusters/" + clusterId + "/me"))
              .json()
              .get("admin")
              .asBoolean());
    }

    // The operator holds another admin certificate (peer), with a real rule.
    ClusterFixture.grant(rrd, LocalRrd.PEER_ID, "*", AclAction.values());
    String path = "/api/clusters/" + clusterId;

    try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.recovery.enabled", "true"))) {
      ui.bean(Database.class)
          .jdbc()
          .sql("UPDATE install SET public_url = :url WHERE id = 1")
          .param("url", ui.baseUrl())
          .update();
      int rootVersion = sessionVersion(ui, root);
      RunningUi.Browser b = ui.freshClient();
      expect(204, b.post("/api/recovery/session", "{\"token\":\"" + recoveryToken(ui) + "\"}"));

      // The recovery account: a new local account, its passphrase, the peer certificate.
      long rescuer =
          expect(201, b.post("/api/auth/register", account("rescuer"))).json().get("id").asLong();
      expect(
          204,
          b.put("/api/session/passphrase", "{\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}"));
      expect(200, b.get("/api/clusters"));
      expect(
          201,
          b.put(
              path + "/certificate",
              ClusterFixture.pemBody(
                  ClusterFixture.read(rrd, "client/peer.crt"),
                  ClusterFixture.read(rrd, "client/peer.key"))));
      assertTrue(expect(200, b.get(path + "/me")).json().get("admin").asBoolean());

      JsonNode summary = expect(200, b.get("/api/recovery")).json();
      assertEquals(rescuer, summary.get("claimed").get("id").asLong());
      assertTrue(summary.get("claimedIsAdmin").asBoolean(), summary.toString());
      assertEquals(2, summary.get("admins").size(), "root and the rescuer");
      long runId = summary.get("runId").asLong();

      // Finishing clears root's admin certificate (its key with it) and ends root's sessions.
      expect(204, b.post("/api/recovery/finish", "{\"clearAdmins\":true}"));
      assertEquals(0, count(ui, "SELECT COUNT(*) FROM user_cert WHERE user_id = " + root));
      assertEquals(1, count(ui, "SELECT COUNT(*) FROM user_cert WHERE user_id = " + rescuer));
      assertEquals(rootVersion + 1, sessionVersion(ui, root));

      // The rescuer goes on as a normal session, a UI admin.
      expect(200, b.get("/api/admin/users"));
      assertTrue(recoveryBanners(b).isEmpty(), "not to the recovery account");

      // root signs in: no UI admin any more, so no banner; once it proves admin again, the banner.
      RunningUi.Browser r = ui.freshClient();
      expect(200, r.post("/api/auth/login", account("root")));
      expect(200, r.post("/api/session/unlock", UNLOCK));
      assertEquals(403, r.get("/api/admin/users").status());
      assertTrue(recoveryBanners(r).isEmpty());
      expect(
          201,
          r.put(
              path + "/certificate",
              ClusterFixture.pemBody(
                  ClusterFixture.read(rrd, "client/client.crt"),
                  ClusterFixture.read(rrd, "client/client.key"))));
      assertTrue(expect(200, r.get(path + "/me")).json().get("admin").asBoolean());
      List<JsonNode> banners = recoveryBanners(r);
      assertEquals(1, banners.size(), banners.toString());
      JsonNode banner = banners.get(0);
      assertEquals(runId, banner.get("runId").asLong());
      assertEquals("rescuer", banner.get("claimedBy").asString());
      assertTrue(banner.get("cleared").asBoolean());
      assertEquals(1, banner.get("clearedCount").asInt());

      expect(204, r.post("/api/banners/recovery/" + runId + "/dismiss", ""));
      assertTrue(recoveryBanners(r).isEmpty());
      assertFalse(expect(200, r.get("/api/recovery")).json().get("running").asBoolean());
    }
  }

  /** A local account; with mail on (R7) it needs an address. */
  private static String account(String name) {
    return "{\"userName\":\""
        + name
        + "\",\"password\":\""
        + ClusterFixture.PASSWORD
        + "\",\"email\":\""
        + name
        + "@example.com\"}";
  }

  private static int sessionVersion(RunningUi ui, long userId) {
    return (int) count(ui, "SELECT session_version FROM app_user WHERE id = " + userId);
  }

  private static long count(RunningUi ui, String sql) {
    return ui.bean(Database.class).jdbc().sql(sql).query(Long.class).single();
  }

  private static List<JsonNode> recoveryBanners(RunningUi.Browser b) {
    List<JsonNode> out = new ArrayList<>();

    for (JsonNode banner : expect(200, b.get("/api/banners")).json().get("banners")) {
      if (banner.get("kind").asString().equals("recoveryRun")) {
        out.add(banner);
      }
    }

    return out;
  }

  private static String recoveryToken(RunningUi ui) {
    Matcher m = TOKEN.matcher(ui.logText());
    assertTrue(m.find(), "no recovery token in the log");
    return m.group(1);
  }
}
