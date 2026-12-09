package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeGitHub;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.SignInFixture;
import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.repository.UserRepository;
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

/**
 * U6b: the recovery account's claim, its gate, clearing the other admins at finish, and the
 * recovery banner. No server: admin certificates are rows, and UI admins are named through {@code
 * TestUiAdmins}.
 */
public class RecoveryClaimApiTest {

  private static final String PASSWORD = "Correct-Horse-9";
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
  void theClaimTheGateAndClearing() {
    Path data = temp.resolve("data");
    long root;
    long bob;
    long cluster;

    // A finished install: root, a UI admin on prod; bob waits for approval.
    try (RunningUi ui = SignInFixture.start(data, github)) {
      SignInFixture.setupThroughMail(ui, idp, github, "approval", List.of());
      idp.nextUser(root());
      assertEquals("/", ui.browser().signIn("corp"));
      SignInFixture.finishSetup(ui);
      root = expect(200, ui.get("/api/session")).json().get("id").asLong();
      bob =
          expect(201, ui.freshClient().post("/api/auth/register", account("bob")))
              .json()
              .get("id")
              .asLong();
      cluster = cluster(ui, "prod");
      certificate(ui, root, cluster, "root");
      certificate(ui, bob, cluster, "bob");
    }

    try (RunningUi ui = RunningUi.start(data, recoveryOn())) {
      hereNow(ui);
      String token = recoveryToken(ui);
      int rootVersion = sessionVersion(ui, root);

      // Without a recovery session nobody signs in.
      RunningUi.Browser stranger = ui.freshClient();
      assertEquals(
          "recovery", reason(expectStatus(503, stranger.post("/api/auth/login", account("bob")))));
      idp.nextUser(root());
      assertEquals("/?signin=refused&reason=recovery", stranger.signIn("corp"));

      // bob, pending, signs in from a recovery session: the recovery account, made active.
      RunningUi.Browser b = ui.freshClient();
      expect(204, b.post("/api/recovery/session", token(token)));
      expect(200, b.get("/api/auth/methods"));
      JsonNode signedIn = expect(200, b.post("/api/auth/login", account("bob"))).json();
      assertEquals(bob, signedIn.get("id").asLong());
      assertEquals("active", signedIn.get("state").asString());

      // Its gate: what becoming an admin needs, and the recovery routes; nothing else.
      expect(200, b.get("/api/session"));
      expect(200, b.get("/api/clusters"));
      expect(200, b.get("/api/clusters/" + cluster + "/certificate"));
      expect(200, b.get("/api/banners"));
      expect(200, b.get("/api/pending"));
      expect(200, b.get("/api/admin/providers"));
      assertEquals("recovery", reason(expectStatus(503, b.get("/api/admin/users"))));
      assertEquals("recovery", reason(expectStatus(503, b.get("/api/clusters/" + cluster))));
      assertEquals(
          "recovery",
          reason(expectStatus(503, b.delete("/api/clusters/" + cluster + "/certificate"))));

      JsonNode summary = expect(200, b.get("/api/recovery")).json();
      long runId = summary.get("runId").asLong();
      assertEquals(bob, summary.get("claimed").get("id").asLong());
      assertFalse(summary.get("claimedIsAdmin").asBoolean());

      // The same account again is fine; another is refused, and is not made.
      expect(200, b.post("/api/auth/login", account("bob")));
      RunningUi.Browser other = ui.freshClient();
      expect(204, other.post("/api/recovery/session", token(token)));
      assertEquals(
          "state", reason(expectStatus(409, other.post("/api/auth/register", account("eve")))));
      idp.nextUser(root());
      assertEquals("/?signin=refused&reason=state", other.signIn("corp"));
      assertEquals(
          0, count(ui, "SELECT COUNT(*) FROM local_credential WHERE email = 'eve@example.com'"));

      // Clearing needs the recovery account's current proof of admin on *.
      assertEquals(
          "state",
          reason(expectStatus(409, b.post("/api/recovery/finish", "{\"clearAdmins\":true}"))));
      ui.admins().grant(bob);
      assertTrue(expect(200, b.get("/api/recovery")).json().get("claimedIsAdmin").asBoolean());
      expect(204, b.post("/api/recovery/finish", "{\"clearAdmins\":true}"));

      // root's admin certificate is gone and its sessions ended; bob's stays.
      assertEquals(0, count(ui, "SELECT COUNT(*) FROM user_cert WHERE user_id = " + root));
      assertEquals(1, count(ui, "SELECT COUNT(*) FROM user_cert WHERE user_id = " + bob));
      assertEquals(rootVersion + 1, sessionVersion(ui, root));
      Map<String, Object> run =
          ui.bean(Database.class)
              .jdbc()
              .sql(
                  """
                  SELECT claimed_user_id, cleared, array_to_string(cleared_user_ids, ',') AS ids
                  FROM recovery_run WHERE id = :id\
                  """)
              .param("id", runId)
              .query()
              .singleRow();
      assertEquals(bob, ((Number) run.get("claimed_user_id")).longValue());
      assertTrue((Boolean) run.get("cleared"));
      assertEquals(Long.toString(root), run.get("ids"));
      List<String> actions = runRows(ui, runId);
      assertTrue(actions.contains("recovery.claim"), actions.toString());
      assertTrue(actions.contains("recovery.clear-admins"), actions.toString());
      assertTrue(actions.contains("recovery.finish"), actions.toString());

      // bob stays signed in, as a normal session; the other recovery session is over.
      assertFalse(expect(200, b.get("/api/recovery")).json().get("running").asBoolean());
      expect(200, b.get("/api/session"));
      assertEquals(403, b.post("/api/recovery/finish", "{}").status());
      assertEquals(401, other.get("/api/admin/providers").status());

      // The banner: to every UI admin but the recovery account, until each dismisses it.
      RunningUi.Browser r = ui.freshClient();
      idp.nextUser(root());
      assertEquals("/", r.signIn("corp"));
      assertTrue(recoveryBanners(r).isEmpty(), "root is no UI admin any more");
      ui.admins().grant(root);
      List<JsonNode> banners = recoveryBanners(r);
      assertEquals(1, banners.size());
      JsonNode banner = banners.get(0);
      assertEquals(runId, banner.get("runId").asLong());
      assertEquals("bob@example.com", banner.get("claimedBy").asString());
      assertTrue(banner.get("cleared").asBoolean());
      assertEquals(1, banner.get("clearedCount").asInt());
      assertNotNull(banner.get("startedAt"));
      assertNotNull(banner.get("finishedAt"));
      assertNull(banner.get("clusterId"), "no cluster fields on a recovery banner");
      assertTrue(recoveryBanners(b).isEmpty(), "not to the recovery account");

      expect(204, r.post("/api/banners/recovery/" + runId + "/dismiss", ""));
      expect(204, r.post("/api/banners/recovery/" + runId + "/dismiss", ""));
      assertTrue(recoveryBanners(r).isEmpty());
      assertEquals(
          "notFound", reason(expectStatus(404, r.post("/api/banners/recovery/999/dismiss", ""))));
      RunningUi.Browser fay = ui.freshClient();
      expect(201, fay.post("/api/auth/register", account("fay")));
      assertEquals(403, fay.post("/api/banners/recovery/" + runId + "/dismiss", "").status());
    }
  }

  @Test
  void disabledAndNewUsersAndARunThatNeverFinished() {
    Path data = temp.resolve("data");
    long root;
    long dave;

    try (RunningUi ui = SignInFixture.start(data, github)) {
      SignInFixture.setupThroughMail(ui, idp, github, "approval", List.of());
      idp.nextUser(root());
      assertEquals("/", ui.browser().signIn("corp"));
      SignInFixture.finishSetup(ui);
      root = expect(200, ui.get("/api/session")).json().get("id").asLong();
      dave =
          expect(201, ui.freshClient().post("/api/auth/register", account("dave")))
              .json()
              .get("id")
              .asLong();
      ui.bean(UserRepository.class).disable(dave);
    }

    long firstRun;

    // Run 1: dave, disabled, is made active; local accounts' e-mail confirmation is skipped.
    try (RunningUi ui = RunningUi.start(data, recoveryOn())) {
      hereNow(ui);
      // As if mail were on: local accounts need a confirmed address.
      ui.bean(Database.class)
          .jdbc()
          .sql(
              """
              INSERT INTO setting (name, setting_value)
              VALUES ('registration.local-email-verification', 'true')\
              """)
          .update();
      RunningUi.Browser b = ui.freshClient();
      expect(204, b.post("/api/recovery/session", token(recoveryToken(ui))));
      firstRun = expect(200, b.get("/api/recovery")).json().get("runId").asLong();
      JsonNode signedIn = expect(200, b.post("/api/auth/login", account("dave"))).json();
      assertEquals("active", signedIn.get("state").asString());
      expect(200, b.get("/api/clusters"));
      List<String> actions = runRows(ui, firstRun);
      assertTrue(actions.contains("recovery.claim"), actions.toString());
      // A start refuses the setting while mail is off.
      ui.bean(Database.class)
          .jdbc()
          .sql("DELETE FROM setting WHERE name = 'registration.local-email-verification'")
          .update();
      // A restart: the run never finishes.
    }

    // Run 2: a new identity through OIDC, in approval mode, is made active.
    try (RunningUi ui = RunningUi.start(data, recoveryOn())) {
      hereNow(ui);
      RunningUi.Browser b = ui.freshClient();
      expect(204, b.post("/api/recovery/session", token(recoveryToken(ui))));
      idp.nextUser(FakeOidcProvider.User.of("newbie", "newbie@example.com", true));
      assertEquals("/", b.signIn("corp"));
      JsonNode session = expect(200, b.get("/api/session")).json();
      assertEquals("active", session.get("state").asString());
      long newbie = session.get("id").asLong();
      JsonNode summary = expect(200, b.get("/api/recovery")).json();
      assertEquals(newbie, summary.get("claimed").get("id").asLong());
      long secondRun = summary.get("runId").asLong();
      expect(204, b.post("/api/recovery/finish", "{\"clearAdmins\":false}"));

      // root sees both: the first run without an end.
      RunningUi.Browser r = ui.freshClient();
      idp.nextUser(root());
      assertEquals("/", r.signIn("corp"));
      ui.admins().grant(root);
      List<JsonNode> banners = recoveryBanners(r);
      assertEquals(2, banners.size(), banners.toString());
      assertEquals(firstRun, banners.get(0).get("runId").asLong());
      assertNull(banners.get(0).get("finishedAt"), "ended without finishing");
      assertEquals(
          "dave@example.com",
          banners.get(0).get("claimedBy").asString(),
          "no name given: the address");
      assertFalse(banners.get(0).get("cleared").asBoolean());
      assertEquals(secondRun, banners.get(1).get("runId").asLong());
      assertNotNull(banners.get(1).get("finishedAt"));
      assertEquals(0, count(ui, "SELECT COUNT(*) FROM user_cert WHERE user_id = " + root));
    }
  }

  @Test
  void duringTheClusterStepTheClaimBecomesTheFirstAccount() {
    Path data = temp.resolve("data");
    long root;

    try (RunningUi ui = SignInFixture.start(data, github)) {
      SignInFixture.setupThroughMail(ui, idp, github, "approval", List.of());
      idp.nextUser(root());
      assertEquals("/", ui.browser().signIn("corp"));
      root = expect(200, ui.get("/api/session")).json().get("id").asLong();
      ui.bean(Database.class)
          .jdbc()
          .sql("UPDATE install SET state = 'CLUSTER' WHERE id = 1")
          .update();
    }

    try (RunningUi ui = RunningUi.start(data, recoveryOn())) {
      hereNow(ui);
      RunningUi.Browser b = ui.freshClient();
      expect(204, b.post("/api/recovery/session", token(recoveryToken(ui))));
      long bob =
          expect(201, b.post("/api/auth/register", account("bob"))).json().get("id").asLong();
      assertEquals(bob, count(ui, "SELECT first_user_id FROM install WHERE id = 1"));
      long runId = expect(200, b.get("/api/recovery")).json().get("runId").asLong();
      assertTrue(runRows(ui, runId).contains("recovery.first-account"));
      expect(204, b.post("/api/recovery/finish", "{}"));

      // After recovery bob is the first account and alone may add the first cluster; others
      // sign in as usual (R8).
      expect(200, b.get("/api/clusters"));
      assertTrue(expect(200, b.get("/api/session")).json().get("canAddCluster").asBoolean());
      idp.nextUser(root());
      RunningUi.Browser r = ui.freshClient();
      assertEquals("/", r.signIn("corp"));
      JsonNode session = expect(200, r.get("/api/session")).json();
      assertEquals(root, session.get("id").asLong());
      assertFalse(session.get("canAddCluster").asBoolean(), session.toString());
    }
  }

  private Map<String, String> recoveryOn() {
    Map<String, String> properties = new HashMap<>(github.properties());
    properties.put("ratchet.ui.recovery.enabled", "true");
    return properties;
  }

  /** A restart listens on a new port: the public URL (in the OAuth redirect URI) follows it. */
  private static void hereNow(RunningUi ui) {
    ui.bean(Database.class)
        .jdbc()
        .sql("UPDATE install SET public_url = :url WHERE id = 1")
        .param("url", ui.baseUrl())
        .update();
  }

  private static FakeOidcProvider.User root() {
    return FakeOidcProvider.User.of("root", "root@example.com", true);
  }

  private static long cluster(RunningUi ui, String name) {
    return ui.bean(Database.class)
        .jdbc()
        .sql(
            """
            INSERT INTO cluster (name, mode, server_ca, server_identity, created_at, updated_at)
            VALUES (:name, 'uploaded', 'ca', 'spiffe://example.org/node/*', 0, 0)
            RETURNING id\
            """)
        .param("name", name)
        .query(Long.class)
        .single();
  }

  /** A certificate of a user holding admin on *, proved long ago. */
  private static void certificate(RunningUi ui, long userId, long clusterId, String name) {
    String spiffe = "spiffe://example.org/user/" + name;
    ui.bean(Database.class)
        .jdbc()
        .sql(
            """
            INSERT INTO user_cert (user_id, cluster_id, spiffe_id, certificate, fingerprint,
                key_algorithm, not_before, not_after, admin_all, rights_checked_at, created_at,
                updated_at)
            VALUES (:user, :cluster, :spiffe, :pem, :fingerprint, 'EC', 0, 4102444800000, TRUE,
                1, 0, 0)\
            """)
        .param("user", userId)
        .param("cluster", clusterId)
        .param("spiffe", spiffe)
        .param("pem", TestCertificates.ec(spiffe).make().certificatePem())
        .param("fingerprint", name)
        .update();
  }

  private static int sessionVersion(RunningUi ui, long userId) {
    return (int) count(ui, "SELECT session_version FROM app_user WHERE id = " + userId);
  }

  private static long count(RunningUi ui, String sql) {
    return ui.bean(Database.class).jdbc().sql(sql).query(Long.class).single();
  }

  /** The actions of audit rows naming a run (as target or detail). */
  private static List<String> runRows(RunningUi ui, long runId) {
    return ui.bean(Database.class)
        .jdbc()
        .sql(
            """
            SELECT action FROM audit_event
            WHERE target = :run OR details LIKE :detail
            ORDER BY id\
            """)
        .param("run", Long.toString(runId))
        .param("detail", "%\"recoveryRun\":\"" + runId + "\"%")
        .query(String.class)
        .list();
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
  private static String account(String name) {
    return "{\"email\":\"" + name + "@example.com\",\"password\":\"" + PASSWORD + "\"}";
  }
}
