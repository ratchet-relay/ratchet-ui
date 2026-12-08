package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestPostgres;
import com.ratchetrelay.ui.crypto.MasterKey;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.service.AuditService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The wizard, steps 1 to 4, and the start's checks of the database and the master key, against the
 * whole application: real HTTP, cookies, CSRF, restarts.
 */
public class SetupFlowTest {

  @TempDir Path temp;

  @Test
  void beforeSetupOnlyTheSetupApiTheAppAndTheActuatorAnswer() {
    try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
      RunningUi.Reply status = ui.get("/api/setup");
      assertEquals(200, status.status());
      assertEquals("setup", status.json().get("mode").asString());
      assertEquals("token", status.json().get("next").asString(), "no setup session");
      assertEquals(12, status.json().get("steps").size());
      assertEquals("token", status.json().get("steps").get(0).get("id").asString());
      assertEquals(1, status.json().get("steps").get(0).get("position").asInt());

      RunningUi.Reply other = ui.get("/api/clusters");
      assertEquals(503, other.status());
      assertTrue(other.contentType().startsWith("application/problem+json"), other.contentType());

      RunningUi.Reply page = ui.get("/");
      assertEquals(200, page.status());
      assertTrue(page.body().contains("Ratchet UI"), page.body());

      assertEquals("UP", ui.management("/actuator/health").json().get("status").asString());
      assertFalse(ui.management("/actuator/health").body().contains("components"), "no details");
      assertEquals(
          "ratchet-ui-backend",
          ui.management("/actuator/info").json().get("build").get("artifact").asString());
      assertEquals(200, ui.management("/actuator/metrics").status());
      assertEquals(404, ui.get("/actuator/health").status(), "no actuator on the main port");
    }
  }

  @Test
  void theTokenOpensASetupSession() {
    try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
      String body = "{\"token\":\"" + ui.token() + "\"}";
      assertEquals(
          403, ui.postWithoutCsrf("/api/setup/session", body).status(), "CSRF header needed");
      RunningUi.Reply noSession = ui.put("/api/setup/master-key", "{\"keyStored\":true}");
      assertEquals(401, noSession.status());
      assertEquals("notSignedIn", noSession.json().get("reason").asString());
      RunningUi.Reply wrong = ui.post("/api/setup/session", "{\"token\":\"WRONG\"}");
      assertEquals(401, wrong.status());
      assertEquals("invalid", wrong.json().get("reason").asString());
      assertEquals(204, ui.post("/api/setup/session", body).status());
      assertEquals(200, ui.put("/api/setup/master-key", "{\"keyStored\":true}").status());
      assertEquals(
          401,
          ui.freshClient()
              .put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}")
              .status(),
          "another browser has no session");
    }
  }

  @Test
  void fiveWrongTokensAMinuteStopAClient() {
    try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
      for (int i = 0; i < 5; i++) {
        assertEquals(401, ui.post("/api/setup/session", "{\"token\":\"WRONG\"}").status());
      }

      RunningUi.Reply limited = ui.post("/api/setup/session", "{\"token\":\"" + ui.token() + "\"}");
      assertEquals(429, limited.status());
      assertEquals("limited", limited.json().get("reason").asString());
    }
  }

  @Test
  void theDatabaseTheKeyAndThePublicUrlInOrder() throws SQLException {
    Path data = temp.resolve("data");

    try (RunningUi ui = RunningUi.start(data)) {
      RunningUi.Reply status = ui.get("/api/setup");
      assertEquals("preset", status.step("database"), "open from the start, by properties");
      assertEquals("todo", status.step("masterKey"));
      ui.openSetupSession();
      RunningUi.Reply early =
          ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}");
      assertEquals(409, early.status(), "the key first");
      assertEquals("outOfOrder", early.json().get("reason").asString());

      JsonNode db = expect(200, ui.get("/api/setup/database")).json();
      assertEquals("PostgreSQL", db.get("server").get("product").asString());
      assertEquals(TestPostgres.username(), db.get("server").get("user").asString());
      assertTrue(
          db.get("server").get("database").asString().startsWith("ratchet_ui_test_"),
          db.toString());
      assertEquals("property", db.get("url").get("source").asString());

      JsonNode key = expect(200, ui.get("/api/setup/master-key")).json();
      String keyId = key.get("keyId").asString();
      assertEquals(MasterKey.fromBase64(RunningUi.installation(data).masterKey()).id(), keyId);
      assertEquals("property", key.get("variable").get("source").asString());
      assertTrue(key.get("file").isNull());
      assertFalse(key.get("bound").asBoolean());
      assertTrue(key.get("warning").asString().contains("nothing can recover it"), key.toString());
      assertEquals(400, ui.put("/api/setup/master-key", "{}").status(), "the copy not confirmed");
      assertEquals(400, ui.put("/api/setup/master-key", "{\"keyStored\":false}").status());
      assertEquals("todo", ui.get("/api/setup").step("masterKey"));

      RunningUi.Reply done = ui.put("/api/setup/master-key", "{\"keyStored\":true}");
      assertEquals("done", done.step("masterKey"));
      assertEquals("publicUrl", done.json().get("next").asString());
      assertTrue(ui.get("/api/setup/master-key").json().get("bound").asBoolean());
      assertEquals(409, ui.put("/api/setup/master-key", "{\"keyStored\":true}").status());

      RunningUi.Reply bad =
          ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com/ratchet\"}");
      assertEquals(400, bad.status());
      assertEquals("invalid", bad.json().get("reason").asString());
      RunningUi.Reply url =
          ui.put("/api/setup/public-url", "{\"url\":\"https://UI.example.com:443/\"}");
      assertEquals("https://ui.example.com", url.json().get("url").asString());
      assertEquals("ui.example.com", url.json().get("relyingPartyId").asString());
      expect(200, ui.put("/api/setup/public-url", "{\"url\":\"https://other.example.com\"}"));
      assertEquals("authentication", ui.get("/api/setup").json().get("next").asString());

      List<AuditEvent> bound =
          ui.bean(AuditService.class).find(AuditQuery.builder().action("setup.master-key").build());
      assertEquals(1, bound.size());
      assertEquals(keyId, bound.get(0).details().get("key-id"));
      String log = ui.logText();
      assertTrue(log.contains("is bound to this install at the master key step"), "the warning");
      assertFalse(log.contains(RunningUi.installation(data).masterKey()), "never the key");
    }

    assertEquals(
        List.of(
            "app_user",
            "audit_event",
            "auth_provider",
            "cluster",
            "cluster_address_map",
            "cluster_issuer",
            "cluster_node",
            "email_token",
            "flyway_schema_history",
            "install",
            "local_credential",
            "passkey",
            "recovery_run",
            "recovery_seen",
            "setting",
            "unlock_passphrase",
            "user_cert",
            "user_login"),
        tables(RunningUi.installation(data).databaseUrl()));
  }

  @Test
  void aRestartKeepsTheStepsAndPrintsANewToken() {
    Path data = temp.resolve("data");
    String first;

    try (RunningUi ui = RunningUi.start(data)) {
      first = ui.token();
      ui.setupThroughPublicUrl();
    }

    try (RunningUi ui = RunningUi.start(data)) {
      assertNotEquals(first, ui.token());
      assertEquals(
          401,
          ui.post("/api/setup/session", "{\"token\":\"" + first + "\"}").status(),
          "old token void");
      RunningUi.Reply status = ui.get("/api/setup");
      assertEquals("done", status.step("publicUrl"));
      assertEquals("preset", status.step("database"));
      assertEquals("done", status.step("masterKey"));
      assertFalse(ui.logText().contains("is bound to this install at the master key step"));
    }
  }

  @Test
  void aKeyNotBoundYetCanChangeAtARestart() {
    Path data = temp.resolve("data");

    try (RunningUi ui = RunningUi.start(data)) {
      ui.openSetupSession();
    }

    String other = MasterKey.generate(new SecureRandom()).toBase64();

    try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.master-key", other))) {
      assertTrue(ui.get("/api/setup").json().get("blocked").isNull());
      assertEquals("todo", ui.get("/api/setup").step("masterKey"));
      ui.openSetupSession();
      assertEquals(
          MasterKey.fromBase64(other).id(),
          ui.get("/api/setup/master-key").json().get("keyId").asString());
    }
  }

  @Test
  void aWrongMissingOrInvalidBoundKeyBlocksAndTheLogSaysWhy() {
    Path data = temp.resolve("data");

    try (RunningUi ui = RunningUi.start(data)) {
      ui.setupThroughPublicUrl();
    }

    String other = MasterKey.generate(new SecureRandom()).toBase64();

    try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.master-key", other))) {
      assertEquals("masterKeyWrong", ui.get("/api/setup").json().get("blocked").asString());
      assertTrue(ui.logText().contains("is not the one this install was set up with"));
      assertFalse(ui.logText().contains(other), "never the key");
    }

    try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.master-key", ""))) {
      assertEquals("masterKeyMissing", ui.get("/api/setup").json().get("blocked").asString());
    }

    try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.master-key", "not-a-key"))) {
      assertEquals("masterKeyInvalid", ui.get("/api/setup").json().get("blocked").asString());
      assertTrue(
          ui.logText().contains("ratchet.ui.master-key: the master key is not valid base64"),
          "the log says why");
    }
  }

  @Test
  void theMasterKeyFromAFileWhosePermissionsAreChecked() throws IOException {
    Path data = temp.resolve("data");
    String key = RunningUi.installation(data).masterKey();
    Path file = temp.resolve("secrets/master key");
    Files.createDirectories(file.getParent());
    Files.writeString(file, key + "\n");
    Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));
    Map<String, String> byFile = Map.of("ratchet.ui.master-key", "file:" + file);

    try (RunningUi ui = RunningUi.start(data, byFile)) {
      ui.openSetupSession();
      assertTrue(ui.get("/api/setup/master-key").json().get("keyId").isNull(), "not loaded");
      RunningUi.Reply refused = ui.put("/api/setup/master-key", "{\"keyStored\":true}");
      assertEquals(409, refused.status());
      String detail = refused.json().get("detail").asString();
      assertTrue(detail.contains("is rw-r--r--: others must have no permission"), detail);
      assertTrue(detail.contains("defaultMode 0440 with the pod's fsGroup"), detail);
    }

    Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("r--r-----"));

    try (RunningUi ui = RunningUi.start(data, byFile)) {
      ui.setupThroughPublicUrl();
      assertEquals(file.toString(), ui.get("/api/setup/master-key").json().get("file").asString());
    }

    // The same key given directly opens the install: the form does not matter.
    try (RunningUi ui = RunningUi.start(data)) {
      assertEquals("done", ui.get("/api/setup").step("masterKey"));
    }

    try (RunningUi ui =
        RunningUi.start(data, Map.of("ratchet.ui.master-key", "file:secrets/key"))) {
      assertEquals("masterKeyInvalid", ui.get("/api/setup").json().get("blocked").asString());
      assertTrue(ui.logText().contains("the file path must be absolute"));
    }
  }

  @Test
  void aPartOrABadDatabaseBlocks() {
    Path data = temp.resolve("data");

    // The user and password without the URL: a broken deploy, not a first install.
    try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.db.url", ""))) {
      assertEquals("databaseNotSet", ui.get("/api/setup").json().get("blocked").asString());
      assertTrue(ui.logText().contains("RATCHET_UI_DB_URL hold nothing"));
    }

    Map<String, String> mysql = Map.of("ratchet.ui.db.url", "jdbc:mysql://localhost/x");

    try (RunningUi ui = RunningUi.start(data, mysql)) {
      assertEquals("databaseError", ui.get("/api/setup").json().get("blocked").asString());
      assertTrue(ui.logText().contains("a PostgreSQL URL starts with jdbc:postgresql://"));
    }

    String missing =
        RunningUi.installation(data).databaseUrl().replaceAll("/[^/]*$", "/no_such_database");

    try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.db.url", missing))) {
      assertEquals("databaseNotFound", ui.get("/api/setup").json().get("blocked").asString());
      assertTrue(ui.logText().contains("cannot connect to DatabaseConfig{url=" + missing));
    }
  }

  @Test
  void aPresetPublicUrlCannotBeChanged() {
    Map<String, String> presets = Map.of("ratchet.ui.public-url", "https://ui.example.com");

    try (RunningUi ui = RunningUi.start(temp.resolve("data"), presets)) {
      RunningUi.Reply status = ui.get("/api/setup");
      assertEquals("preset", status.step("publicUrl"));
      assertEquals("preset", status.step("database"));
      assertEquals("todo", status.step("masterKey"));
      assertEquals("token", status.json().get("next").asString());
      ui.openSetupSession();
      assertEquals("masterKey", ui.get("/api/setup").json().get("next").asString());
      assertEquals(
          "preset",
          ui.put("/api/setup/public-url", "{\"url\":\"https://x.example.com\"}")
              .json()
              .get("reason")
              .asString());
      assertEquals(
          "done", ui.put("/api/setup/master-key", "{\"keyStored\":true}").step("masterKey"));
    }
  }

  private static List<String> tables(String url) throws SQLException {
    List<String> out = new ArrayList<>();

    try (Connection c =
            DriverManager.getConnection(url, TestPostgres.username(), TestPostgres.password());
        Statement s = c.createStatement();
        ResultSet rs =
            s.executeQuery(
                """
                SELECT tablename FROM pg_tables WHERE schemaname = 'public'
                ORDER BY tablename\
                """)) {
      while (rs.next()) {
        out.add(rs.getString(1));
      }
    }

    return out;
  }
}
