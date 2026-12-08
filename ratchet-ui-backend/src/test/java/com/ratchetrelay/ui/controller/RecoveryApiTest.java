package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeGitHub;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.SignInFixture;
import com.ratchetrelay.ui.config.Database;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/** U6a: recovery mode, its token, the summary, fixing sign-in, and finishing without a claim. */
public class RecoveryApiTest {

  private static final String PASSWORD = "correct horse battery";
  private static final Pattern TOKEN = Pattern.compile("Recovery token: (ratchet_[0-9A-Z]+)");

  @TempDir Path temp;

  private FakeOidcProvider idp;
  private FakeGitHub github;

  @BeforeEach
  void start() {
    idp = FakeOidcProvider.start();
    github = FakeGitHub.start();
  }

  @AfterEach
  void stop() {
    idp.close();
    github.close();
  }

  @Test
  void recoveryFixesSignInAndFinishes() {
    Path data = temp.resolve("data");
    long root;
    long bob;

    // A finished install: root signs in through corp; bob waits for approval.
    try (RunningUi ui = SignInFixture.start(data, github)) {
      SignInFixture.setupThroughMail(ui, idp, github, "approval", List.of());
      idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
      assertEquals("/", ui.browser().signIn("corp"));
      SignInFixture.finishSetup(ui);
      root = expect(200, ui.get("/api/session")).json().get("id").asLong();
      RunningUi.Browser b = ui.freshClient();
      bob = expect(201, b.post("/api/auth/register", account("bob"))).json().get("id").asLong();
      adminCertificate(ui, root);
    }

    try (RunningUi ui = RunningUi.start(data, recoveryOn())) {
      String token = recoveryToken(ui);
      assertFalse(ui.logText().contains("Setup token:"));

      // Before the token: only whether recovery runs; everything else 503.
      JsonNode status = expect(200, ui.get("/api/recovery")).json();
      assertTrue(status.get("running").asBoolean());
      assertNull(status.get("admins"), "no summary without a recovery session");
      assertEquals("recovery", reason(expectStatus(503, ui.get("/api/auth/methods"))));
      assertEquals("recovery", reason(expectStatus(503, ui.get("/api/session"))));
      assertEquals("recovery", reason(expectStatus(503, ui.get("/api/admin/providers"))));
      assertEquals("recovery", reason(expectStatus(503, ui.get("/api/clusters"))));
      assertEquals("recovery", reason(expectStatus(503, ui.post("/api/auth/login", login()))));
      assertNotEquals(503, ui.get("/").status(), "static files are served");
      assertEquals(401, ui.get("/api/recovery/x").status());

      assertEquals(
          "invalid", reason(expectStatus(401, ui.post("/api/recovery/session", token("WRONG")))));
      expect(204, ui.post("/api/recovery/session", token(token.toLowerCase())));

      JsonNode summary = expect(200, ui.get("/api/recovery")).json();
      long runId = summary.get("runId").asLong();
      assertNotNull(summary.get("startedAt"));
      assertEquals(1, summary.get("admins").size());
      JsonNode admin = summary.get("admins").get(0);
      assertEquals(root, admin.get("userId").asLong());
      assertEquals("prod", admin.get("clusters").get(0).get("name").asString());
      assertNotNull(admin.get("clusters").get(0).get("provedAt"));
      assertEquals(List.of("corp", "github", "local"), slugs(summary.get("loginMethods")));
      assertEquals("approval", summary.get("registrationMode").asString());
      assertEquals(0, summary.get("allowedDomains").size());
      assertFalse(summary.get("localEmailVerification").asBoolean());
      assertEquals(1, summary.get("pendingCount").asInt());
      assertEquals(bob, summary.get("pending").get(0).get("id").asLong());
      assertEquals(0, summary.get("disabledCount").asInt());
      assertFalse(summary.get("clearAdminsDefault").asBoolean());

      // Fixing sign-in through the admin routes; the lock-out guard does not apply.
      expect(200, ui.get("/api/admin/providers"));
      expect(200, ui.put("/api/admin/providers/corp", "{\"enabled\":false}"));
      expect(200, ui.put("/api/admin/domains", "{\"allowedDomains\":[\"other.com\"]}"));
      expect(200, ui.put("/api/admin/settings", "{\"registrationMode\":\"open\"}"));
      expect(200, ui.get("/api/admin/registrations"));
      JsonNode approved =
          expect(200, ui.post("/api/admin/registrations/" + bob + "/approve", "")).json();
      assertEquals("active", approved.get("state").asString());
      assertTrue(approved.get("approvedBy").isNull());
      expect(200, ui.post("/api/admin/users/" + root + "/disable", ""));
      expect(200, ui.post("/api/admin/users/" + root + "/enable", ""));

      // The rest stays closed, even to a recovery session.
      assertEquals("recovery", reason(expectStatus(503, ui.get("/api/admin/users"))));
      assertEquals("recovery", reason(expectStatus(503, ui.get("/api/admin/audit"))));
      assertEquals("recovery", reason(expectStatus(503, ui.get("/api/session"))));

      // Audit rows of the recovery session name the run, and no user.
      List<String> actions = recoveryRows(ui, runId);
      assertTrue(actions.contains("recovery.start"), actions.toString());
      assertTrue(actions.contains("recovery.session:ok"), actions.toString());
      assertTrue(actions.contains("recovery.session:failed"), actions.toString());
      assertTrue(actions.contains("user.approve:"), actions.toString());

      // Clearing needs a recovery account (U6b).
      assertEquals(
          "state",
          reason(expectStatus(409, ui.post("/api/recovery/finish", "{\"clearAdmins\":true}"))));
      RunningUi.Browser other = ui.freshClient();
      expect(204, other.post("/api/recovery/session", token(token)));
      expect(204, ui.post("/api/recovery/finish", "{}"));
      assertTrue(recoveryRows(ui, runId).contains("recovery.finish:"));
      assertTrue(ui.logText().contains("Remove ratchet.ui.recovery.enabled"));

      // Back to normal at once: recovery sessions are over, and people sign in.
      assertFalse(expect(200, ui.get("/api/recovery")).json().get("running").asBoolean());
      assertEquals(401, other.get("/api/admin/providers").status());
      assertEquals(
          "notRecovering",
          reason(expectStatus(409, ui.post("/api/recovery/session", token(token)))));
      expect(200, ui.freshClient().get("/api/auth/methods"));
      RunningUi.Browser bobs = ui.freshClient();
      expect(200, bobs.post("/api/auth/login", login()));
      assertEquals("active", expect(200, bobs.get("/api/session")).json().get("state").asString());
      Map<String, Object> run =
          ui.bean(Database.class)
              .jdbc()
              .sql("SELECT finished_at, cleared, client_address FROM recovery_run WHERE id = :id")
              .param("id", runId)
              .query()
              .singleRow();
      assertNotNull(run.get("finished_at"));
      assertFalse((Boolean) run.get("cleared"));
      assertNotNull(run.get("client_address"));
    }
  }

  @Test
  void duringTheClusterStepAndTheTokenLimit() {
    Path data = temp.resolve("data");

    try (RunningUi ui = RunningUi.start(data)) {
      ui.bean(Database.class)
          .jdbc()
          .sql("UPDATE install SET state = 'CLUSTER' WHERE id = 1")
          .update();
      assertEquals(
          "notRecovering", reason(expectStatus(409, ui.post("/api/recovery/session", token("X")))));
      assertFalse(expect(200, ui.get("/api/recovery")).json().get("running").asBoolean());
    }

    try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.recovery.enabled", "true"))) {
      String token = recoveryToken(ui);
      // The cluster step's gate stands aside: recovery decides.
      assertEquals("recovery", reason(expectStatus(503, ui.get("/api/setup"))));

      for (int i = 0; i < 5; i++) {
        expectStatus(401, ui.post("/api/recovery/session", token("WRONG")));
      }

      assertEquals(
          "limited", reason(expectStatus(429, ui.post("/api/recovery/session", token(token)))));
    }
  }

  @Test
  void theSwitchBeforeSetupIsFinishedIsIgnored() {
    try (RunningUi ui =
        RunningUi.start(temp.resolve("data"), Map.of("ratchet.ui.recovery.enabled", "true"))) {
      String log = ui.logText();
      assertTrue(log.contains("setup is not finished: no recovery"), log);
      assertFalse(log.contains("Recovery token:"));
      assertNotNull(ui.token(), "the setup token serves");
      assertFalse(expect(200, ui.get("/api/recovery")).json().get("running").asBoolean());
      assertEquals(
          "notRecovering", reason(expectStatus(409, ui.post("/api/recovery/session", token("X")))));
      expect(200, ui.get("/api/setup"));
    }
  }

  private Map<String, String> recoveryOn() {
    Map<String, String> properties = new HashMap<>(github.properties());
    properties.put("ratchet.ui.recovery.enabled", "true");
    return properties;
  }

  /** A cluster and a certificate of the user holding admin on *, proved now. */
  private static void adminCertificate(RunningUi ui, long userId) {
    Database database = ui.bean(Database.class);
    long cluster =
        database
            .jdbc()
            .sql(
                """
                INSERT INTO cluster (name, mode, server_ca, server_identity, created_at, updated_at)
                VALUES ('prod', 'uploaded', 'ca', 'spiffe://example.org/node/*', 0, 0)
                RETURNING id\
                """)
            .query(Long.class)
            .single();
    database
        .jdbc()
        .sql(
            """
            INSERT INTO user_cert (user_id, cluster_id, spiffe_id, certificate, fingerprint,
                key_algorithm, not_before, not_after, admin_all, rights_checked_at, created_at,
                updated_at)
            VALUES (:user, :cluster, 'spiffe://example.org/user/root', 'cert', 'ff', 'EC', 0,
                4102444800000, TRUE, 1, 0, 0)\
            """)
        .param("user", userId)
        .param("cluster", cluster)
        .update();
  }

  /** The actions (with the outcome of token checks) of audit rows naming a run, and no user. */
  private static List<String> recoveryRows(RunningUi ui, long runId) {
    List<String> out = new ArrayList<>();
    ui.bean(Database.class)
        .jdbc()
        .sql(
            """
            SELECT action, outcome FROM audit_event
            WHERE user_id IS NULL AND (target = :run OR details LIKE :detail)
            ORDER BY id\
            """)
        .param("run", Long.toString(runId))
        .param("detail", "%\"recoveryRun\":\"" + runId + "\"%")
        .query(rs -> {
          String action = rs.getString("action");
          boolean session = action.equals("recovery.session");
          boolean start = action.equals("recovery.start");
          out.add(start ? action : action + ":" + (session ? rs.getString("outcome") : ""));
        });
    return out;
  }

  private static String recoveryToken(RunningUi ui) {
    Matcher m = TOKEN.matcher(ui.logText());
    assertTrue(m.find(), "no recovery token in the log");
    return m.group(1);
  }

  private static List<String> slugs(JsonNode methods) {
    List<String> out = new ArrayList<>();

    for (JsonNode m : methods) {
      out.add(m.get("slug").asString());
    }

    return out;
  }

  private static RunningUi.Reply expectStatus(int status, RunningUi.Reply reply) {
    assertEquals(status, reply.status(), reply.body());
    return reply;
  }

  private static String reason(RunningUi.Reply r) {
    JsonNode reason = r.json().get("reason");
    assertNotNull(reason, "no reason in " + r);
    return reason.asString();
  }

  private static String token(String token) {
    return "{\"token\":\"" + token + "\"}";
  }

  /** A local account; with mail on (R7) it needs an address. */
  private static String account(String userName) {
    return "{\"userName\":\""
        + userName
        + "\",\"password\":\""
        + PASSWORD
        + "\",\"email\":\""
        + userName
        + "@example.com\"}";
  }

  private static String login() {
    return account("bob");
  }
}
