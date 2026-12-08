package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestPostgres;
import com.ratchetrelay.ui.TestServerCertificates;
import com.ratchetrelay.ui.crypto.MasterKey;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * R6c: the operator's config file names the public URL, the port, and the environment variables
 * holding the TLS certificate and key, the database and the master key. A file that cannot be used
 * stops the start; the app serves HTTPS with the certificate (plain HTTP only with {@code
 * ratchet.ui.plain-http}); the wizard shows the environment read-only. A database or key that
 * cannot be used at run time blocks the UI instead.
 */
public class SetupInfrastructureTest {

  private static final SecureRandom RANDOM = new SecureRandom();

  @TempDir Path temp;

  @Test
  void aConfigFileThatCannotBeUsedStopsTheStart() {
    String plain = RunningUi.configFile(RunningUi.freePort(), "http://localhost:1", false);
    String tls = RunningUi.configFile(RunningUi.freePort(), "https://localhost:1", true);
    TestServerCertificates.Issued certificate = TestServerCertificates.localhost();
    TestServerCertificates.Issued other = TestServerCertificates.localhost();

    assertTrue(startFails(null, plainHttp(variables())).contains("ratchet-ui.yml"));
    assertTrue(
        startFails(
                plain.replace("${TEST_DB_URL}", "jdbc:postgresql://db/x"), plainHttp(variables()))
            .contains("ratchet.ui.db.url must name an environment variable"));
    assertTrue(
        startFails(
                plain.replace("    master-key: ${TEST_MASTER_KEY}\n", ""), plainHttp(variables()))
            .contains("ratchet.ui.master-key is missing"));
    Map<String, String> noPassword = plainHttp(variables());
    noPassword.remove("TEST_DB_PASSWORD");
    assertTrue(
        startFails(plain, noPassword)
            .contains("the variable TEST_DB_PASSWORD (ratchet.ui.db.password) holds nothing"));
    Map<String, String> noKey = plainHttp(variables());
    noKey.put("TEST_MASTER_KEY", "");
    assertTrue(startFails(plain, noKey).contains("TEST_MASTER_KEY"));
    String noTls = startFails(plain, variables());
    assertTrue(noTls.contains("ratchet.ui.tls.certificate is missing"), noTls);
    assertTrue(noTls.contains("public-url must start with https://"), noTls);
    Map<String, String> mismatch = variables();
    mismatch.put("TEST_TLS_CERTIFICATE", certificate.certificatePem());
    mismatch.put("TEST_TLS_KEY", other.keyPem());
    assertTrue(startFails(tls, mismatch).contains("The TLS certificate cannot be served"));
  }

  @Test
  void servesHttpsWithTheCertificateAndShowsTheEnvironment() {
    TestServerCertificates.Issued certificate = TestServerCertificates.localhost();
    int port = RunningUi.freePort();
    Map<String, String> properties = variables();
    properties.put("TEST_TLS_CERTIFICATE", certificate.certificatePem());
    properties.put("TEST_TLS_KEY", certificate.keyPem());
    String file = RunningUi.configFile(port, "https://localhost:" + port, true);

    try (RunningUi ui =
        RunningUi.startWith(temp.resolve("data"), file, properties, certificate.trust())) {
      assertEquals("https://localhost:" + port, ui.baseUrl());
      ui.openSetupSession();
      JsonNode environment = expect(200, ui.get("/api/setup/environment")).json();
      assertTrue(environment.get("https").asBoolean());
      assertEquals(port, environment.get("port").asInt());
      assertEquals("https://localhost:" + port, environment.get("publicUrl").asString());
      assertTrue(environment.get("configFile").asString().endsWith("ratchet-ui.yml"));
      assertEquals(List.of("privateIssuer"), warnings(environment));
      assertTrue(environment.get("certificate").get("names").toString().contains("localhost"));
      assertEquals("PostgreSQL", environment.get("database").get("product").asString());
      assertFalse(environment.get("masterKeyId").isNull());
      assertFalse(environment.toString().contains("PRIVATE KEY"), "never the key");
      assertEquals(
          200, ui.management("/actuator/health/readiness").status(), "management stays on HTTP");
      assertFalse(ui.logText().contains("PRIVATE KEY"), "the key never reaches the log");
    }
  }

  @Test
  void aSelfSignedCertificateIsServedWithAWarning() {
    TestServerCertificates.Issued certificate = TestServerCertificates.selfSigned("localhost");
    Map<String, String> properties = variables();
    properties.put("TEST_TLS_CERTIFICATE", certificate.certificatePem());
    properties.put("TEST_TLS_KEY", certificate.keyPem());
    String file = RunningUi.configFile(RunningUi.freePort(), "https://ratchet.example.com", true);

    try (RunningUi ui =
        RunningUi.startWith(temp.resolve("data"), file, properties, certificate.trust())) {
      ui.openSetupSession();
      JsonNode environment = expect(200, ui.get("/api/setup/environment")).json();
      List<String> warnings = warnings(environment);
      assertTrue(warnings.contains("selfSigned"), warnings.toString());
      assertTrue(warnings.contains("notInCertificate"), warnings.toString());
      assertTrue(environment.get("certificate").get("selfSigned").asBoolean());
      assertTrue(ui.logText().contains("self-signed"), "the log warns");
    }
  }

  @Test
  void plainHttpShowsNoCertificate() {
    Path data = temp.resolve("data");

    try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.plain-http", "true"))) {
      JsonNode status = ui.get("/api/setup").json();
      assertTrue(status.get("blocked").isNull());
      assertEquals("token", status.get("steps").get(0).get("id").asString());
      assertEquals("masterKey", status.get("steps").get(1).get("id").asString());
      ui.openSetupSession();
      JsonNode environment = expect(200, ui.get("/api/setup/environment")).json();
      assertFalse(environment.get("https").asBoolean());
      assertTrue(environment.get("certificate").isNull());
      assertEquals(ui.baseUrl(), environment.get("publicUrl").asString());
      JsonNode key = expect(200, ui.get("/api/setup/master-key")).json();
      assertEquals(environment.get("masterKeyId").asString(), key.get("keyId").asString());
      assertFalse(key.get("bound").asBoolean());
      expect(200, ui.put("/api/setup/master-key", "{\"keyStored\":true}"));
      assertEquals("done", step(ui, "masterKey"));
      assertTrue(ui.logText().contains("Plain HTTP"), "the log says it serves plain HTTP");
    }
  }

  @Test
  void aStepAnEarlierBuildStoredStillReads() throws SQLException {
    Path data = temp.resolve("data");

    try (RunningUi ui = RunningUi.start(data)) {
      ui.setupThroughMasterKey();
    }

    setStepDone(data, "PUBLIC_URL");

    try (RunningUi ui = RunningUi.start(data)) {
      ui.openSetupSession();
      assertEquals("done", step(ui, "masterKey"));
    }

    setStepDone(data, "DATABASE");

    try (RunningUi ui = RunningUi.start(data)) {
      ui.openSetupSession();
      assertEquals("todo", step(ui, "masterKey"));
    }
  }

  @Test
  void aDatabaseThatCannotOpenBlocksUntilItCan() {
    String name = "late_" + ProcessHandle.current().pid() + "_" + System.nanoTime();
    Map<String, String> properties =
        Map.of("TEST_DB_URL", TestPostgres.url(name), "ratchet.ui.db.retry", "500ms");

    try (RunningUi ui = RunningUi.start(temp.resolve("data"), properties)) {
      assertEquals("databaseNotFound", ui.get("/api/setup").json().get("blocked").asString());
      reason(503, "databaseNotFound", ui.get("/api/auth/methods"));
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
  void aBoundKeyWrongOrInvalidBlocks() {
    Path data = temp.resolve("data");

    try (RunningUi ui = RunningUi.start(data)) {
      ui.setupThroughMasterKey();
    }

    String other = MasterKey.generate(RANDOM).toBase64();

    try (RunningUi ui = RunningUi.start(data, Map.of("TEST_MASTER_KEY", other))) {
      assertEquals("masterKeyWrong", ui.get("/api/setup").json().get("blocked").asString());
      reason(503, "masterKeyWrong", ui.get("/api/auth/methods"));
      reason(503, "masterKeyWrong", ui.post("/api/setup/session", "{\"token\":\"x\"}"));
      assertEquals(503, ui.management("/actuator/health/readiness").status());
    }

    try (RunningUi ui = RunningUi.start(data, Map.of("TEST_MASTER_KEY", "not-a-key"))) {
      assertEquals("masterKeyInvalid", ui.get("/api/setup").json().get("blocked").asString());
      assertFalse(ui.logText().contains("not-a-key"), "never the value");
    }

    try (RunningUi ui = RunningUi.start(data)) {
      assertTrue(ui.get("/api/setup").json().get("blocked").isNull(), "the right key again");
    }
  }

  /** The start's failure, every cause's message joined. */
  private String startFails(String configFile, Map<String, String> properties) {
    Path data = temp.resolve("failing-" + System.nanoTime());
    Throwable thrown =
        assertThrows(
            RuntimeException.class, () -> RunningUi.startWith(data, configFile, properties, null));
    StringBuilder text = new StringBuilder();

    for (Throwable t = thrown; t != null; t = t.getCause()) {
      text.append(t.getMessage()).append(" | ");
    }

    assertFalse(text.toString().contains("jdbc:postgresql://db/x/"), "no value in the message");
    return text.toString();
  }

  /** The test variables for a new database and key, plain HTTP not allowed. */
  private static Map<String, String> variables() {
    Map<String, String> out = new HashMap<>();
    out.put("TEST_DB_URL", TestPostgres.newDatabase());
    out.put("TEST_DB_USERNAME", TestPostgres.username());
    out.put("TEST_DB_PASSWORD", TestPostgres.password());
    out.put("TEST_MASTER_KEY", MasterKey.generate(RANDOM).toBase64());
    return out;
  }

  private static Map<String, String> plainHttp(Map<String, String> variables) {
    variables.put("ratchet.ui.plain-http", "true");
    return variables;
  }

  private static List<String> warnings(JsonNode environment) {
    List<String> out = new ArrayList<>();

    for (JsonNode w : environment.get("certificate").get("warnings")) {
      out.add(w.asString());
    }

    return out;
  }

  private static void setStepDone(Path data, String step) throws SQLException {
    try (Connection c = RunningUi.connect(data);
        Statement s = c.createStatement()) {
      s.executeUpdate("UPDATE install SET step_done = '" + step + "'");
    }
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
