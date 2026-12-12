package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestPostgres;
import com.ratchetrelay.ui.config.Database;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The wizard, steps 1 and 2, and the start's checks of the database and the master key, against the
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
      assertEquals(8, status.json().get("steps").size());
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
          ui.freshClient().get("/api/setup/environment").status(),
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
  void theEnvironmentThenTheMasterKey() throws SQLException {
    Path data = temp.resolve("data");

    try (RunningUi ui = RunningUi.start(data)) {
      assertEquals("todo", ui.get("/api/setup").step("masterKey"));
      ui.openSetupSession();
      JsonNode db = expect(200, ui.get("/api/setup/environment")).json().get("database");
      assertEquals("PostgreSQL", db.get("product").asString());
      assertEquals(TestPostgres.username(), db.get("user").asString());
      assertTrue(db.get("database").asString().startsWith("ratchet_ui_test_"), db.toString());

      JsonNode key = expect(200, ui.get("/api/setup/master-key")).json();
      String keyId = key.get("keyId").asString();
      assertEquals(MasterKey.fromBase64(RunningUi.installation(data).masterKey()).id(), keyId);
      assertFalse(key.get("bound").asBoolean());
      assertTrue(key.get("warning").asString().contains("nothing can recover it"), key.toString());
      assertEquals(400, ui.put("/api/setup/master-key", "{}").status(), "the copy not confirmed");
      assertEquals(400, ui.put("/api/setup/master-key", "{\"keyStored\":false}").status());
      assertEquals("todo", ui.get("/api/setup").step("masterKey"));

      RunningUi.Reply done = ui.put("/api/setup/master-key", "{\"keyStored\":true}");
      assertEquals("done", done.step("masterKey"));
      assertEquals("authentication", done.json().get("next").asString());
      assertTrue(ui.get("/api/setup/master-key").json().get("bound").asBoolean());
      assertEquals(409, ui.put("/api/setup/master-key", "{\"keyStored\":true}").status());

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
            "admin_lost",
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
  void aRestartKeepsTheStepsAndTheToken() {
    Path data = temp.resolve("data");
    String first;

    try (RunningUi ui = RunningUi.start(data)) {
      first = ui.token();
      ui.setupThroughMasterKey();
    }

    try (RunningUi ui = RunningUi.start(data)) {
      assertEquals(first, ui.token(), "printed again");
      expect(204, ui.post("/api/setup/session", "{\"token\":\"" + first + "\"}"));
      RunningUi.Reply status = ui.get("/api/setup");
      assertEquals("done", status.step("masterKey"));
      assertFalse(ui.logText().contains("is bound to this install at the master key step"));
    }
  }

  @Test
  void instancesOnOneDatabaseShareTheFirstOnesToken() {
    Path data = temp.resolve("data");

    try (RunningUi first = RunningUi.start(data);
        RunningUi second = RunningUi.start(data)) {
      String token = first.token();
      // One JVM sets up logging once: the second instance writes to the first one's log.
      Matcher printed =
          Pattern.compile("Setup token: (ratchet_[0-9A-Z]+)").matcher(first.logText());
      List<String> tokens = new ArrayList<>();

      while (printed.find()) {
        tokens.add(printed.group(1));
      }

      assertEquals(List.of(token, token), tokens, "each instance prints the stored token");
      assertEquals(token, storedToken(second));
      expect(204, second.post("/api/setup/session", "{\"token\":\"" + token + "\"}"));
      expect(204, first.post("/api/setup/session", "{\"token\":\"" + token + "\"}"));
      first.setupThroughMasterKey();
      assertEquals("done", second.get("/api/setup").step("masterKey"), "one install");
    }
  }

  @Test
  void endingSetupModeClearsTheStoredToken() {
    try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
      assertEquals(ui.token(), storedToken(ui));
      ClusterFixture.setUpThroughFirstAccount(ui);
      ClusterFixture.endSetupMode(ui);
      assertNull(storedToken(ui));
    }
  }

  /** The setup token in the install row, as the instances share it. */
  private static String storedToken(RunningUi ui) {
    return ui.bean(Database.class)
        .jdbc()
        .sql("SELECT setup_token FROM install WHERE id = 1")
        .query(String.class)
        .optional()
        .orElse(null);
  }

  @Test
  void aKeyNotBoundYetCanChangeAtARestart() {
    Path data = temp.resolve("data");

    try (RunningUi ui = RunningUi.start(data)) {
      ui.openSetupSession();
    }

    String other = MasterKey.generate(new SecureRandom()).toBase64();

    try (RunningUi ui = RunningUi.start(data, Map.of("TEST_MASTER_KEY", other))) {
      assertTrue(ui.get("/api/setup").json().get("blocked").isNull());
      assertEquals("todo", ui.get("/api/setup").step("masterKey"));
      ui.openSetupSession();
      assertEquals(
          MasterKey.fromBase64(other).id(),
          ui.get("/api/setup/master-key").json().get("keyId").asString());
    }
  }

  @Test
  void aWrongOrInvalidBoundKeyBlocksAndTheLogSaysWhy() {
    Path data = temp.resolve("data");

    try (RunningUi ui = RunningUi.start(data)) {
      ui.setupThroughMasterKey();
    }

    String other = MasterKey.generate(new SecureRandom()).toBase64();

    try (RunningUi ui = RunningUi.start(data, Map.of("TEST_MASTER_KEY", other))) {
      assertEquals("masterKeyWrong", ui.get("/api/setup").json().get("blocked").asString());
      assertTrue(ui.logText().contains("is not the one this install was set up with"));
      assertFalse(ui.logText().contains(other), "never the key");
    }

    try (RunningUi ui = RunningUi.start(data, Map.of("TEST_MASTER_KEY", "not-a-key"))) {
      assertEquals("masterKeyInvalid", ui.get("/api/setup").json().get("blocked").asString());
      assertTrue(
          ui.logText().contains("TEST_MASTER_KEY: the master key is not valid base64"),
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
    Map<String, String> byFile = Map.of("TEST_MASTER_KEY", "file:" + file);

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
      ui.setupThroughMasterKey();
    }

    // The same key given directly opens the install: the form does not matter.
    try (RunningUi ui = RunningUi.start(data)) {
      assertEquals("done", ui.get("/api/setup").step("masterKey"));
    }

    try (RunningUi ui = RunningUi.start(data, Map.of("TEST_MASTER_KEY", "file:secrets/key"))) {
      assertEquals("masterKeyInvalid", ui.get("/api/setup").json().get("blocked").asString());
      assertTrue(ui.logText().contains("the file path must be absolute"));
    }
  }

  @Test
  void aBadDatabaseBlocks() {
    Path data = temp.resolve("data");

    Map<String, String> mysql = Map.of("TEST_DB_URL", "jdbc:mysql://localhost/x");

    try (RunningUi ui = RunningUi.start(data, mysql)) {
      assertEquals("databaseError", ui.get("/api/setup").json().get("blocked").asString());
      assertTrue(ui.logText().contains("a PostgreSQL URL starts with jdbc:postgresql://"));
    }

    String missing =
        RunningUi.installation(data).databaseUrl().replaceAll("/[^/]*$", "/no_such_database");

    try (RunningUi ui = RunningUi.start(data, Map.of("TEST_DB_URL", missing))) {
      assertEquals("databaseNotFound", ui.get("/api/setup").json().get("blocked").asString());
      assertTrue(ui.logText().contains("cannot connect to DatabaseConfig{url=" + missing));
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
