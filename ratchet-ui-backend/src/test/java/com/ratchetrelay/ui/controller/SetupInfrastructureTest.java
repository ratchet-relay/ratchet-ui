package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestPostgres;
import com.ratchetrelay.ui.crypto.MasterKey;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * R6a: the UI starts with no database and no master key; the wizard names the variables holding
 * them, opens the database, loads and binds the key, and writes the config file that a later start
 * reads. A database or key in force that cannot be used blocks the UI instead of stopping it.
 */
public class SetupInfrastructureTest {

  private static final SecureRandom RANDOM = new SecureRandom();

  @TempDir Path temp;

  @Test
  void startsWithNothingSetAndTheWizardNamesTheDatabaseAndTheKey() throws IOException {
    Path data = temp.resolve("data");
    String key = MasterKey.generate(RANDOM).toBase64();
    Map<String, String> variables = variables(TestPostgres.newDatabase(), key);

    try (RunningUi ui = RunningUi.startWithNothingSet(data, variables)) {
      JsonNode status = ui.get("/api/setup").json();
      assertEquals("setup", status.get("mode").asString());
      assertTrue(status.get("blocked").isNull());
      assertEquals(
          List.of("token", "database", "masterKey", "publicUrl"),
          List.of(
              status.get("steps").get(0).get("id").asString(),
              status.get("steps").get(1).get("id").asString(),
              status.get("steps").get(2).get("id").asString(),
              status.get("steps").get(3).get("id").asString()));
      assertTrue(ui.token().startsWith("ratchet_"), ui.token());
      assertEquals(
          200, ui.management("/actuator/health/readiness").status(), "the wizard is ready");
      RunningUi.Reply closed = ui.get("/api/auth/methods");
      assertEquals(503, closed.status());
      assertEquals("noDatabase", closed.json().get("reason").asString());

      ui.openSetupSession();
      JsonNode before = expect(200, ui.get("/api/setup/database")).json();
      assertEquals("none", before.get("url").get("source").asString());
      assertFalse(before.get("url").get("set").asBoolean());
      assertTrue(before.get("server").isNull());
      reason(409, "outOfOrder", ui.post("/api/setup/master-key", "{\"variable\":\"CORP_MK\"}"));
      reason(
          409,
          "outOfOrder",
          ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}"));

      RunningUi.Reply unset = ui.post("/api/setup/database", database("CORP_DB_URL", "NOPE"));
      reason(400, "notSet", unset);
      assertTrue(unset.json().get("detail").asString().contains("NOPE"), unset.body());
      reason(400, "invalidName", ui.post("/api/setup/database", database("1BAD", "CORP_DB_PASS")));

      JsonNode open =
          expect(200, ui.post("/api/setup/database", database("CORP_DB_URL", "CORP_DB_PASS")))
              .json();
      assertEquals("PostgreSQL", open.get("server").get("product").asString());
      assertEquals("CORP_DB_URL", open.get("url").get("name").asString());
      assertEquals("file", open.get("url").get("source").asString());
      assertTrue(open.get("password").get("set").asBoolean());
      reason(
          409,
          "alreadyDone",
          ui.post("/api/setup/database", database("CORP_DB_URL", "CORP_DB_PASS")));
      assertEquals("done", step(ui, "database"));
      assertEquals("done", step(ui, "token"));

      JsonNode file = expect(200, ui.get("/api/setup/config-file")).json();
      Path written = RunningUi.folder(data).resolve("ratchet-ui.yml");
      assertTrue(file.get("written").asBoolean());
      assertEquals(written.toString(), file.get("path").asString());
      assertEquals(Files.readString(written), file.get("text").asString());
      assertTrue(file.get("text").asString().contains("url: \"${CORP_DB_URL:}\""), file.toString());
      assertFalse(file.get("text").asString().contains("jdbc:"), "names only");
      assertEquals(
          "rw-r-----", PosixFilePermissions.toString(Files.getPosixFilePermissions(written)));

      reason(409, "outOfOrder", ui.put("/api/setup/master-key", "{\"keyStored\":true}"));
      reason(400, "notSet", ui.post("/api/setup/master-key", "{\"variable\":\"NOT_THERE\"}"));
      reason(
          400, "invalidKey", ui.post("/api/setup/master-key", "{\"variable\":\"CORP_DB_USER\"}"));
      JsonNode loaded =
          expect(200, ui.post("/api/setup/master-key", "{\"variable\":\"CORP_MK\"}")).json();
      assertEquals(MasterKey.fromBase64(key).id(), loaded.get("keyId").asString());
      assertEquals("CORP_MK", loaded.get("variable").get("name").asString());
      assertFalse(loaded.get("bound").asBoolean());
      expect(200, ui.put("/api/setup/master-key", "{\"keyStored\":true}"));
      assertTrue(Files.readString(written).contains("master-key: \"${CORP_MK:}\""));
      expect(200, ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}"));
      assertFalse(ui.logText().contains(key), "the key never reaches the log");
    }

    // A later start: the config file names the variables, which the environment still holds.
    try (RunningUi ui = RunningUi.startWithNothingSet(data, variables)) {
      assertTrue(ui.get("/api/setup").json().get("blocked").isNull());
      ui.openSetupSession();
      assertEquals("done", step(ui, "database"));
      assertEquals("done", step(ui, "masterKey"));
      assertEquals("done", step(ui, "publicUrl"));
      JsonNode key2 = expect(200, ui.get("/api/setup/master-key")).json();
      assertTrue(key2.get("bound").asBoolean());
      assertEquals("CORP_MK", key2.get("variable").get("name").asString());
      assertEquals("file", key2.get("variable").get("source").asString());
    }

    // The database's secret did not load: a broken deploy, not a first install.
    try (RunningUi ui = RunningUi.startWithNothingSet(data, Map.of("CORP_MK", key))) {
      assertEquals("databaseNotSet", ui.get("/api/setup").json().get("blocked").asString());
      assertEquals(503, ui.management("/actuator/health/readiness").status(), "not ready");
      assertFalse(ui.logText().contains("Setup token:"), "no wizard");
      assertTrue(
          ui.logText().contains("CORP_DB_URL, CORP_DB_USER, CORP_DB_PASS hold nothing"),
          "the log names the variables");
    }
  }

  @Test
  void partOfTheDatabaseSettingsBlocks() {
    Map<String, String> urlOnly = Map.of("ratchet.ui.db.url", TestPostgres.newDatabase());

    try (RunningUi ui = RunningUi.startWithNothingSet(temp.resolve("data"), urlOnly)) {
      assertEquals("databaseNotSet", ui.get("/api/setup").json().get("blocked").asString());
      assertTrue(ui.logText().contains("RATCHET_UI_DB_USERNAME hold nothing"), "the log says what");
      assertFalse(ui.logText().contains("Setup token:"), "no wizard");
    }
  }

  @Test
  void theDatabaseStepSaysWhyItCannotOpen() {
    Map<String, String> variables = new HashMap<>(variables(TestPostgres.newDatabase(), "-"));
    variables.put("NOWHERE_URL", "jdbc:postgresql://127.0.0.1:1/nothing");
    variables.put("MISSING_URL", TestPostgres.url("never_made_" + System.nanoTime()));
    variables.put("WRONG_PASS", "not-the-password-xyz");
    variables.put("BAD_URL", "jdbc:mysql://db/x");

    try (RunningUi ui = RunningUi.startWithNothingSet(temp.resolve("data"), variables)) {
      ui.openSetupSession();
      reason(
          422,
          "databaseUnreachable",
          ui.post("/api/setup/database", database("NOWHERE_URL", "CORP_DB_PASS")));
      reason(
          422,
          "databaseNotFound",
          ui.post("/api/setup/database", database("MISSING_URL", "CORP_DB_PASS")));
      RunningUi.Reply refused =
          ui.post("/api/setup/database", database("CORP_DB_URL", "WRONG_PASS"));
      reason(422, "databaseAuthFailed", refused);
      assertFalse(refused.body().contains("not-the-password-xyz"), refused.body());
      reason(400, "invalid", ui.post("/api/setup/database", database("BAD_URL", "CORP_DB_PASS")));
      assertTrue(expect(200, ui.get("/api/setup/database")).json().get("server").isNull());
      assertFalse(ui.logText().contains("not-the-password-xyz"));
    }
  }

  @Test
  void aDatabaseInForceThatCannotOpenBlocksUntilItCan() {
    String name = "late_" + ProcessHandle.current().pid() + "_" + System.nanoTime();
    Map<String, String> properties =
        Map.of(
            "ratchet.ui.db.url", TestPostgres.url(name),
            "ratchet.ui.db.username", TestPostgres.username(),
            "ratchet.ui.db.password", TestPostgres.password(),
            "ratchet.ui.db.retry", "500ms");

    try (RunningUi ui = RunningUi.startWithNothingSet(temp.resolve("data"), properties)) {
      assertEquals("databaseNotFound", ui.get("/api/setup").json().get("blocked").asString());
      RunningUi.Reply other = ui.get("/api/auth/methods");
      reason(503, "databaseNotFound", other);
      reason(503, "databaseNotFound", ui.post("/api/setup/session", "{\"token\":\"x\"}"));
      assertFalse(ui.logText().contains("Setup token:"), "blocked: no token");
      assertEquals(503, ui.management("/actuator/health/readiness").status(), "not ready");
      assertEquals(200, ui.management("/actuator/health/liveness").status(), "but alive");

      TestPostgres.createDatabase(name);
      Instant until = Instant.now().plus(Duration.ofSeconds(20));

      while (!ui.get("/api/setup").json().get("blocked").isNull()) {
        assertTrue(Instant.now().isBefore(until), "the retry opened the database");
        Thread.onSpinWait();
      }

      assertTrue(ui.token().startsWith("ratchet_"));
      assertEquals(200, ui.get("/api/auth/methods").status());
      assertEquals(200, ui.management("/actuator/health/readiness").status());
    }
  }

  @Test
  void aBoundKeyMissingOrWrongBlocks() {
    Path data = temp.resolve("data");

    try (RunningUi ui = RunningUi.start(data)) {
      ui.setupThroughPublicUrl();
    }

    String other = MasterKey.generate(RANDOM).toBase64();

    try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.master-key", other))) {
      assertEquals("masterKeyWrong", ui.get("/api/setup").json().get("blocked").asString());
      reason(503, "masterKeyWrong", ui.get("/api/auth/methods"));
      reason(503, "masterKeyWrong", ui.post("/api/setup/session", "{\"token\":\"x\"}"));
      assertEquals(503, ui.management("/actuator/health/readiness").status());
    }

    try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.master-key", ""))) {
      assertEquals("masterKeyMissing", ui.get("/api/setup").json().get("blocked").asString());
    }

    try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.master-key", "not-a-key"))) {
      assertEquals("masterKeyInvalid", ui.get("/api/setup").json().get("blocked").asString());
    }

    try (RunningUi ui = RunningUi.start(data)) {
      assertTrue(ui.get("/api/setup").json().get("blocked").isNull(), "the right key again");
    }
  }

  @Test
  void aReadOnlyFolderShowsTheFileToDeploy() throws IOException {
    Path data = RunningUi.folder(temp.resolve("data"));
    Files.setPosixFilePermissions(data, PosixFilePermissions.fromString("r-xr-xr-x"));
    // Root writes a read-only folder anyway (the CI container): ConfigFileImplTest covers it there.
    Assumptions.assumeFalse(Files.isWritable(data), "the folder is still writable (root)");

    try (RunningUi ui =
        RunningUi.startWithNothingSet(data, variables(TestPostgres.newDatabase(), "-"))) {
      ui.openSetupSession();
      expect(200, ui.post("/api/setup/database", database("CORP_DB_URL", "CORP_DB_PASS")));
      JsonNode file = expect(200, ui.get("/api/setup/config-file")).json();
      assertFalse(file.get("written").asBoolean());
      assertEquals("readOnly", file.get("notWrittenBecause").asString());
      assertTrue(file.get("text").asString().contains("password: \"${CORP_DB_PASS:}\""));
      assertFalse(Files.exists(data.resolve("ratchet-ui.yml")));
    } finally {
      Files.setPosixFilePermissions(data, PosixFilePermissions.fromString("rwx------"));
    }
  }

  private static Map<String, String> variables(String url, String key) {
    return Map.of(
        "CORP_DB_URL",
        url,
        "CORP_DB_USER",
        TestPostgres.username(),
        "CORP_DB_PASS",
        TestPostgres.password(),
        "CORP_MK",
        key);
  }

  private static String database(String url, String password) {
    return """
    {"url":"%s","username":"CORP_DB_USER","password":"%s"}\
    """
        .formatted(url, password);
  }

  private static String step(RunningUi ui, String id) {
    for (JsonNode step : ui.get("/api/setup").json().get("steps")) {
      if (step.get("id").asString().equals(id)) {
        return step.get("state").asString();
      }
    }

    throw new AssertionError("no step " + id);
  }

  private static void reason(int status, String reason, RunningUi.Reply reply) {
    assertEquals(status, reply.status(), reply.body());
    assertEquals(reason, reply.json().get("reason").asString(), reply.body());
  }
}
