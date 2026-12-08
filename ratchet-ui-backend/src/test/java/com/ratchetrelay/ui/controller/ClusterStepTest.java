package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.rule;
import static com.ratchetrelay.ui.controller.IssuerApiTest.count;
import static com.ratchetrelay.ui.controller.IssuerApiTest.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.FakeCluster;
import com.ratchetrelay.ui.FakeClusterSource;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.SignInFixture;
import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.setup.TokenCheck;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.SignInService;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The first cluster after setup mode, through the whole app without a server (r5.md R5b, r8.md):
 * ending setup mode ({@code POST /api/setup/finish}), the state while the first cluster waits
 * (every user signs in, only the first account adds a cluster, {@code canAddCluster}), a restart
 * during it, and its end on B at the first proof of admin on {@code *}. Mode {@code issued} is in
 * {@code ClusterStepIssuedTest}; the same against a server in {@code ClusterStepIT}.
 */
public class ClusterStepTest {

  private static final String ROOT = "spiffe://example.org/user/root";
  private static final TestCertificates.Made CERT = TestCertificates.ec(ROOT).signedByCa().make();
  private static final String BODY =
      ClusterFixture.clusterBody(
          "prod",
          List.of("127.0.0.1:1"),
          TestCertificates.pem(List.of(CERT.chain().get(1))),
          null,
          CERT.certificatePem(),
          CERT.keyPem());
  private static final String FINISH = "/api/setup/finish";
  private static final String UNLOCK =
      "{\"method\":\"passphrase\",\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}";

  @TempDir Path temp;

  @Test
  void endingSetupMode() {
    try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
      ui.setupThroughMasterKey();
      reason(409, "outOfOrder", ui.post(FINISH, ""), "authentication");
      reason(503, null, ui.post("/api/clusters", BODY), null);

      expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}"));
      expect(200, ui.put("/api/setup/authentication", "{\"allowedDomains\":[]}"));
      reason(409, "outOfOrder", ui.post(FINISH, ""), "smtp");
      SignInFixture.mailOn(ui);
      expect(201, ui.post("/api/setup/first-account", account("root")));
      reason(409, "outOfOrder", ui.post(FINISH, ""), "registration");
      expect(200, ui.put("/api/setup/registration", "{\"mode\":\"open\"}"));
      expect(200, ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":false}"));
      reason(409, "outOfOrder", ui.post(FINISH, ""), "unlock");
      expect(204, ui.put("/api/session/passphrase", passphrase()));
      noNext(ui.get("/api/setup").json());

      // Going back stays possible until setup mode ends.
      expect(200, ui.put("/api/setup/registration", "{\"mode\":\"approval\"}"));
      expect(200, ui.put("/api/setup/registration", "{\"mode\":\"open\"}"));

      // Only the first account's setup session ends it.
      RunningUi.Browser tokenOnly = ui.freshClient();
      tokenOnly.openSetupSession();
      reason(403, "firstAccount", tokenOnly.post(FINISH, ""), null);
      assertTrue(find(ui, "setup.finish").isEmpty());

      JsonNode ended = expect(200, ui.post(FINISH, "")).json();
      assertEquals("cluster", ended.get("mode").asString());
      noNext(ended);

      for (JsonNode step : ended.get("steps")) {
        assertFalse(step.get("id").asString().equals("cluster"), ended.toString());
        assertEquals("done", step.get("state").asString(), ended.toString());
      }

      long root = expect(200, ui.get("/api/session")).json().get("id").asLong();
      AuditEvent finish = only(ui, "setup.finish");
      assertEquals(root, finish.userId().orElseThrow());
      assertTrue(ui.logText().contains("Setup mode ended: the setup token is void"));

      // The token is void, and the wizard's steps are closed.
      String token = ui.token();
      assertEquals(
          TokenCheck.SETUP_DONE, ui.bean(SetupService.class).checkToken(token, "127.0.0.1"));
      reason(
          409,
          "state",
          ui.freshClient().post("/api/setup/session", "{\"token\":\"" + token + "\"}"),
          null);
      reason(403, null, ui.post(FINISH, ""), null);
      reason(403, null, ui.put("/api/setup/registration", "{\"mode\":\"approval\"}"), null);
      // A setup session that never signed in ends with setup mode.
      reason(401, "notSignedIn", tokenOnly.get("/api/setup/registration"), null);

      // The session carries on, signed in and unlocked, without the setup authority; it alone
      // may add a cluster.
      JsonNode session = expect(200, ui.get("/api/session")).json();
      assertFalse(session.get("setup").asBoolean(), session.toString());
      assertFalse(session.get("admin").asBoolean(), session.toString());
      assertTrue(session.get("canAddCluster").asBoolean(), session.toString());
      assertEquals(0, expect(200, ui.get("/api/clusters")).json().size());
      assertEquals("cluster", ui.get("/api/setup").json().get("mode").asString());
    }
  }

  @Test
  void everyoneSignsInWhileTheFirstClusterWaits() {
    try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
      ClusterFixture.setUpThroughFirstAccount(ui);
      ClusterFixture.endSetupMode(ui);
      ui.bean(SignInService.class)
          .registerLocal("ann", ClusterFixture.PASSWORD, null, SignInMode.NORMAL);

      // The first account: the normal routes, the cluster routes, no admin routes.
      expect(200, ui.get("/api/session"));
      expect(200, ui.get("/api/session/audit"));
      expect(200, ui.get("/api/banners"));
      expect(200, ui.get("/api/pending"));
      expect(200, ui.get("/api/clusters"));
      reason(404, "notFound", ui.get("/api/clusters/42"), null);
      reason(404, "notFound", ui.get("/api/clusters/42/issuer"), null);
      reason(403, null, ui.get("/api/admin/settings"), null);
      reason(403, null, ui.get("/api/admin/users"), null);

      // Anyone else signs in and registers as after setup, sees no cluster and cannot add one.
      RunningUi.Browser stranger = ui.freshClient();
      assertEquals(
          "cluster", expect(200, stranger.get("/api/setup")).json().get("mode").asString());
      JsonNode methods = expect(200, stranger.get("/api/auth/methods")).json();
      assertTrue(methods.get("localRegistration").asBoolean(), methods.toString());
      reason(401, "notSignedIn", stranger.get("/api/clusters"), null);
      JsonNode bob = expect(201, stranger.post("/api/auth/register", account("bob"))).json();
      assertFalse(bob.get("canAddCluster").asBoolean(), bob.toString());
      assertEquals(0, expect(200, stranger.get("/api/clusters")).json().size());
      reason(403, null, stranger.post("/api/clusters", BODY), null);
      reason(403, null, stranger.get("/api/clusters/issuer-key-stores"), null);
      reason(403, null, stranger.get("/api/admin/users"), null);

      RunningUi.Browser annBrowser = ui.freshClient();
      JsonNode ann = expect(200, annBrowser.post("/api/auth/login", account("ann"))).json();
      assertFalse(ann.get("admin").asBoolean(), ann.toString());
      assertFalse(ann.get("canAddCluster").asBoolean(), ann.toString());
      assertTrue(
          find(ui, "auth.sign-in").stream().noneMatch(e -> e.outcome() == AuditOutcome.DENIED));

      // The first account signs in from any browser, with no setup token, and may add a
      // cluster: the session starts locked.
      RunningUi.Browser again = ui.freshClient();
      JsonNode root = expect(200, again.post("/api/auth/login", account("root"))).json();
      assertTrue(root.get("canAddCluster").asBoolean(), root.toString());
      expect(200, again.get("/api/clusters"));
      assertEquals(423, again.post("/api/clusters", BODY).status());
      expect(200, again.post("/api/session/unlock", UNLOCK));
      reason(502, "connectionFailed", again.post("/api/clusters", BODY), null);
      assertEquals(0, count(ui, "SELECT COUNT(*) FROM cluster"), "nothing saved");
      expect(204, again.post("/api/session/logout", ""));
      reason(401, "notSignedIn", again.get("/api/clusters"), null);
    }
  }

  @Test
  void aRestartDuringTheClusterStep() {
    Path data = temp.resolve("data");

    try (RunningUi ui = RunningUi.start(data)) {
      ClusterFixture.setUpThroughFirstAccount(ui);
      ClusterFixture.endSetupMode(ui);
    }

    try (RunningUi ui = RunningUi.start(data)) {
      assertFalse(ui.logText().contains("Setup token:"), "no setup token");
      JsonNode status = expect(200, ui.get("/api/setup")).json();
      assertEquals("cluster", status.get("mode").asString());
      noNext(status);
      assertEquals("done", ui.get("/api/setup").step("token"));
      reason(409, "state", ui.post("/api/setup/session", "{\"token\":\"AAAA-BBBB\"}"), null);

      JsonNode root = expect(200, ui.post("/api/auth/login", account("root"))).json();
      assertTrue(root.get("canAddCluster").asBoolean(), root.toString());
      expect(200, ui.post("/api/session/unlock", UNLOCK));
      expect(200, ui.get("/api/clusters"));
      reason(403, null, ui.get("/api/admin/settings"), null);
    }
  }

  @Test
  void theGateEndsAtTheFirstProofOnB() {
    try (RunningUi ui = RunningUi.start(temp.resolve("data"), Map.of(), FakeClusterSource.class)) {
      long root = ClusterFixture.setUpThroughFirstAccount(ui);
      ClusterFixture.endSetupMode(ui);
      FakeCluster fake = ui.bean(FakeCluster.class);
      fake.groups(List.of());

      // Not admin on *: refused, nothing saved, the first cluster still waits.
      fake.acls(1, List.of(rule(ROOT, "*", "monitor")));
      reason(403, "notAdmin", ui.post("/api/clusters", BODY), null);
      assertEquals(0, count(ui, "SELECT COUNT(*) FROM cluster"));
      assertEquals("cluster", ui.get("/api/setup").json().get("mode").asString());
      assertTrue(find(ui, "setup.first-cluster").isEmpty());

      fake.acls(2, List.of(rule(ROOT, "*", "admin")));
      JsonNode created = expect(201, ui.post("/api/clusters", BODY)).json();
      long id = created.get("cluster").get("id").asLong();
      assertTrue(created.get("me").get("admin").asBoolean(), created.toString());

      JsonNode status = expect(200, ui.get("/api/setup")).json();
      assertEquals("done", status.get("mode").asString());
      AuditEvent first = only(ui, "setup.first-cluster");
      assertEquals(root, first.userId().orElseThrow());
      assertEquals(id, first.clusterId().orElseThrow());
      assertEquals("uploaded", first.details().get("mode"));
      assertTrue(ui.logText().contains("Setup is finished: the first cluster is added"));

      // The app serves everything: root is an admin, and others sign in and register.
      expect(200, ui.get("/api/admin/settings"));
      expect(200, ui.get("/api/clusters/" + id + "/groups"));
      JsonNode session = expect(200, ui.get("/api/session")).json();
      assertTrue(session.get("admin").asBoolean(), session.toString());
      assertTrue(session.get("canAddCluster").asBoolean(), session.toString());
      RunningUi.Browser ann = ui.freshClient();
      JsonNode annSession = expect(201, ann.post("/api/auth/register", account("ann"))).json();
      assertFalse(annSession.get("canAddCluster").asBoolean(), annSession.toString());
      expect(200, ann.get("/api/clusters"));
      reason(409, "state", ann.post("/api/setup/session", "{\"token\":\"AAAA-BBBB\"}"), null);
      reason(401, "notSignedIn", ui.freshClient().get("/api/session"), null);
      reason(401, "notSignedIn", ui.freshClient().get("/api/clusters"), null);

      // A second cluster closes nothing more.
      String other = BODY.replace("\"prod\"", "\"other\"");
      expect(201, ui.post("/api/clusters", other));
      assertEquals(1, find(ui, "setup.first-cluster").size());
    }
  }

  private static JsonNode reason(int status, String reason, RunningUi.Reply reply, String names) {
    assertEquals(status, reply.status(), reply.body());
    JsonNode json = reply.json();

    if (reason != null) {
      assertEquals(reason, json.get("reason").asString(), reply.body());
    }

    if (names != null) {
      assertTrue(json.get("detail").asString().contains(names), reply.body());
    }

    return json;
  }

  /** Every step done: no next step. */
  private static void noNext(JsonNode status) {
    JsonNode next = status.path("next");
    assertTrue(next.isNull() || next.isMissingNode(), status.toString());
  }

  private static AuditEvent only(RunningUi ui, String action) {
    List<AuditEvent> rows = find(ui, action);
    assertEquals(1, rows.size(), action + ": " + rows);
    assertEquals(AuditOutcome.OK, rows.get(0).outcome());
    return rows.get(0);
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

  private static String passphrase() {
    return "{\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}";
  }
}
