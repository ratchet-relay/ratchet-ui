package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestPostgres;
import com.ratchetrelay.ui.TestServerCertificates;
import com.ratchetrelay.ui.crypto.MasterKey;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * R6b: the TLS step. Until HTTPS is on, or HTTP is chosen, only the token and the TLS step answer;
 * the HTTPS choice checks the certificate and switches the running app to HTTPS (no restart), ends
 * every session and prints a new token; a later start serves HTTPS from the config file; a TLS
 * certificate in force that cannot be served blocks the UI.
 */
public class SetupTlsTest {

  private static final SecureRandom RANDOM = new SecureRandom();
  private static final Duration SWITCH = Duration.ofSeconds(20);

  @TempDir Path temp;

  @Test
  void theHttpsChoiceSwitchesTheRunningAppAndALaterStartServesHttps() throws Exception {
    Path data = temp.resolve("data");
    TestServerCertificates.Issued tls = TestServerCertificates.localhost();
    TestServerCertificates.Issued other = TestServerCertificates.localhost();
    Map<String, String> variables = variables(tls);
    variables.put("OTHER_KEY", other.keyPem());
    Instant expired = Instant.now().minus(Duration.ofDays(1));
    TestServerCertificates.Issued old =
        TestServerCertificates.issued(expired.minus(Duration.ofDays(90)), expired, "localhost");
    variables.put("OLD_CERT", old.certificatePem());
    variables.put("OLD_KEY", old.keyPem());

    try (RunningUi ui = start(data, variables)) {
      JsonNode status = ui.get("/api/setup").json();
      assertEquals(List.of("token", "tls", "database"), ids(status, 3));
      assertEquals("todo", step(ui, "tls"));
      assertTrue(ui.logText().contains("plain HTTP until the TLS step"), "the log says so");
      reason(503, "tls", ui.get("/api/auth/methods"));
      String first = ui.token();

      ui.openSetupSession();
      reason(503, "tls", ui.get("/api/setup/database"));
      JsonNode before = expect(200, ui.get("/api/setup/tls")).json();
      assertTrue(before.get("choice").isNull());
      assertFalse(before.get("serving").asBoolean());
      assertEquals(ui.port(), before.get("port").asInt());
      assertEquals("none", before.get("switchState").asString());
      assertTrue(before.get("httpsUrl").isNull());
      assertEquals("none", before.get("certificate").get("source").asString());

      reason(400, "invalidName", ui.post("/api/setup/tls", https("1BAD", "CORP_TLS_KEY", null)));
      reason(400, "notSet", ui.post("/api/setup/tls", https("CORP_TLS_CERT", "NOPE", null)));
      reason(
          400,
          "invalidKey",
          ui.post("/api/setup/tls", https("CORP_TLS_CERT", "CORP_DB_URL", null)));
      reason(
          422,
          "certificateInvalid",
          ui.post("/api/setup/tls", https("CORP_DB_URL", "CORP_TLS_KEY", null)));
      reason(
          422, "keyMismatch", ui.post("/api/setup/tls", https("CORP_TLS_CERT", "OTHER_KEY", null)));
      reason(
          422, "certificateExpired", ui.post("/api/setup/tls", https("OLD_CERT", "OLD_KEY", null)));
      reason(
          400,
          "invalidPort",
          ui.post("/api/setup/tls", https("CORP_TLS_CERT", "CORP_TLS_KEY", 70000)));

      int port = ui.port();
      JsonNode switching =
          expect(200, ui.post("/api/setup/tls", https("CORP_TLS_CERT", "CORP_TLS_KEY", null)))
              .json();
      assertEquals("switching", switching.get("switchState").asString());
      assertEquals("https://localhost:" + port + "/", switching.get("httpsUrl").asString());
      assertEquals(
          List.of("localhost", "127.0.0.1"), strings(switching.get("checked").get("names")));
      assertEquals(List.of("privateIssuer"), strings(switching.get("checked").get("warnings")));
      reason(
          409,
          "alreadyDone",
          ui.post("/api/setup/tls", https("CORP_TLS_CERT", "CORP_TLS_KEY", null)));

      awaitHttps(port, tls.trust());
      ui.servesHttps(port, tls.trust());
      assertEquals(400, plainStatus(port), "plain HTTP no longer answers");
      String second = ui.token();
      assertNotEquals(first, second, "a new token after the switch");
      assertEquals("todo", step(ui, "token"), "the session over plain HTTP ended");
      reason(401, "notSignedIn", ui.get("/api/setup/tls"));

      ui.openSetupSession();
      JsonNode after = expect(200, ui.get("/api/setup/tls")).json();
      assertEquals("https", after.get("choice").asString());
      assertTrue(after.get("serving").asBoolean());
      assertEquals("none", after.get("switchState").asString());
      assertEquals("done", step(ui, "tls"));
      assertEquals("CORP_TLS_CERT", after.get("certificate").get("name").asString());
      assertEquals("file", after.get("certificate").get("source").asString());

      JsonNode file = expect(200, ui.get("/api/setup/config-file")).json();
      String text = file.get("text").asString();
      assertTrue(text.contains("certificate: \"${CORP_TLS_CERT:}\""), text);
      assertTrue(text.contains("enabled: true"), text);
      assertTrue(file.get("deployed").asBoolean());
      assertFalse(text.contains("BEGIN"), "names only");

      expect(200, ui.post("/api/setup/database", database()));
      expect(200, ui.post("/api/setup/master-key", "{\"variable\":\"CORP_MK\"}"));
      expect(200, ui.put("/api/setup/master-key", "{\"keyStored\":true}"));
      JsonNode elsewhere =
          expect(200, ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}"))
              .json();
      assertEquals(List.of("notInCertificate"), strings(elsewhere.get("warnings")));
      JsonNode here =
          expect(200, ui.put("/api/setup/public-url", "{\"url\":\"" + ui.baseUrl() + "\"}")).json();
      assertEquals(List.of(), strings(here.get("warnings")));
      assertFalse(ui.logText().contains("PRIVATE KEY"), "the key never reaches the log");
    }

    // A later start serves HTTPS from the config file.
    try (RunningUi ui = start(data, variables)) {
      ui.servesHttps(ui.port(), tls.trust());
      assertTrue(ui.get("/api/setup").json().get("blocked").isNull());
      ui.openSetupSession();
      assertEquals("done", step(ui, "tls"));
      assertTrue(expect(200, ui.get("/api/setup/tls")).json().get("serving").asBoolean());
      reason(409, "alreadyDone", ui.post("/api/setup/tls/http", "{}"));
    }

    // The certificate's variable holds nothing now: blocked, on plain HTTP, no token.
    Map<String, String> lost = new HashMap<>(variables);
    lost.remove("CORP_TLS_CERT");

    try (RunningUi ui = start(data, lost)) {
      assertEquals("tlsNotSet", ui.get("/api/setup").json().get("blocked").asString());
      assertEquals(503, ui.management("/actuator/health/readiness").status(), "not ready");
      assertFalse(ui.logText().contains("Setup token:"), "no wizard");
      assertTrue(ui.logText().contains("CORP_TLS_CERT hold nothing"), ui.logText());
    }

    // It holds what is not a certificate.
    Map<String, String> broken = new HashMap<>(variables);
    broken.put("CORP_TLS_CERT", "not a certificate");

    try (RunningUi ui = start(data, broken)) {
      assertEquals("tlsInvalid", ui.get("/api/setup").json().get("blocked").asString());
    }
  }

  @Test
  void theHttpsChoiceMovesToAnotherPortAndReadsFiles() throws Exception {
    Path data = temp.resolve("data");
    TestServerCertificates.Issued tls = TestServerCertificates.selfSigned("localhost", "127.0.0.1");
    Path certificate = temp.resolve("tls.crt");
    Path key = temp.resolve("tls.key");
    Files.writeString(certificate, tls.certificatePem());
    Files.writeString(key, tls.keyPem());
    Files.setPosixFilePermissions(key, PosixFilePermissions.fromString("r--------"));
    Map<String, String> variables = new HashMap<>();
    variables.put("CORP_TLS_CERT", "file:" + certificate);
    variables.put("CORP_TLS_KEY", "file:" + key);
    int port = freePort();
    // The port from the config file, not a flag: the step may change it.
    Files.createDirectories(data);
    Files.writeString(data.resolve("ratchet-ui.yml"), "server:\n  port: 0\n");
    variables.put("server.port", RunningUi.UNSET);

    try (RunningUi ui = start(data, variables)) {
      ui.openSetupSession();
      JsonNode switching =
          expect(200, ui.post("/api/setup/tls", https("CORP_TLS_CERT", "CORP_TLS_KEY", port)))
              .json();
      assertEquals(port, switching.get("port").asInt());
      assertTrue(switching.get("checked").get("selfSigned").asBoolean());
      assertEquals(List.of("selfSigned"), strings(switching.get("checked").get("warnings")));
      awaitHttps(port, tls.trust());
      ui.servesHttps(port, tls.trust());
      ui.openSetupSession();
      assertEquals(port, expect(200, ui.get("/api/setup/tls")).json().get("port").asInt());
      String text = expect(200, ui.get("/api/setup/config-file")).json().get("text").asString();
      assertTrue(text.contains("port: " + port), text);
    }
  }

  @Test
  void theHttpChoiceStaysOnPlainHttpForGood() {
    Path data = temp.resolve("data");

    try (RunningUi ui = start(data, new HashMap<>())) {
      ui.openSetupSession();
      JsonNode chosen = expect(200, ui.post("/api/setup/tls/http", "{}")).json();
      assertEquals("http", chosen.get("choice").asString());
      assertFalse(chosen.get("serving").asBoolean());
      assertTrue(chosen.get("httpsUrl").isNull());
      assertEquals("done", step(ui, "tls"));
      assertEquals(200, ui.get("/api/setup/database").status(), "the next step answers");
      String text = expect(200, ui.get("/api/setup/config-file")).json().get("text").asString();
      assertTrue(text.contains("enabled: false"), text);
    }

    try (RunningUi ui = start(data, new HashMap<>())) {
      ui.openSetupSession();
      assertEquals("done", step(ui, "tls"), "read from the config file, not preset");
      assertEquals("http", expect(200, ui.get("/api/setup/tls")).json().get("choice").asString());
    }
  }

  @Test
  void tlsSetAboveTheConfigFileIsPreset() {
    // RunningUi's own default: ratchet.ui.tls.enabled false, as a flag.
    try (RunningUi ui = RunningUi.startWithNothingSet(temp.resolve("data"), Map.of())) {
      ui.openSetupSession();
      assertEquals("preset", step(ui, "tls"));
      assertEquals("http", expect(200, ui.get("/api/setup/tls")).json().get("choice").asString());
      reason(409, "preset", ui.post("/api/setup/tls/http", "{}"));
      reason(409, "preset", ui.post("/api/setup/tls", https("A_CERT", "A_KEY", null)));
    }
  }

  private static RunningUi start(Path data, Map<String, String> variables) {
    Map<String, String> properties = new HashMap<>(variables);
    properties.put("ratchet.ui.tls.enabled", RunningUi.UNSET);
    return RunningUi.startWithNothingSet(data, properties);
  }

  private static Map<String, String> variables(TestServerCertificates.Issued tls) {
    Map<String, String> variables = new HashMap<>();
    variables.put("CORP_DB_URL", TestPostgres.newDatabase());
    variables.put("CORP_DB_USER", TestPostgres.username());
    variables.put("CORP_DB_PASS", TestPostgres.password());
    variables.put("CORP_MK", MasterKey.generate(RANDOM).toBase64());
    variables.put("CORP_TLS_CERT", tls.certificatePem());
    variables.put("CORP_TLS_KEY", tls.keyPem());
    return variables;
  }

  /** Waits until the port answers HTTPS. */
  private static void awaitHttps(int port, SSLContext trust) throws InterruptedException {
    HttpClient client =
        HttpClient.newBuilder().sslContext(trust).connectTimeout(Duration.ofSeconds(2)).build();
    URI uri = URI.create("https://localhost:" + port + "/api/setup");
    Instant until = Instant.now().plus(SWITCH);

    while (Instant.now().isBefore(until)) {
      try {
        HttpResponse<String> r =
            client.send(
                HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofString());

        if (r.statusCode() == 200) {
          return;
        }
      } catch (IOException e) {
        // Not switched yet.
      }

      Thread.sleep(200);
    }

    throw new AssertionError("no HTTPS on port " + port + " within " + SWITCH);
  }

  /** The status plain HTTP gets from a port. */
  private static int plainStatus(int port) throws IOException, InterruptedException {
    HttpClient client = HttpClient.newHttpClient();
    URI uri = URI.create("http://localhost:" + port + "/api/setup");
    return client
        .send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofString())
        .statusCode();
  }

  private static int freePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      return socket.getLocalPort();
    }
  }

  private static String https(String certificate, String key, Integer port) {
    return """
    {"certificateVariable":"%s","keyVariable":"%s","port":%s}\
    """
        .formatted(certificate, key, port);
  }

  private static String database() {
    return """
    {"url":"CORP_DB_URL","username":"CORP_DB_USER","password":"CORP_DB_PASS"}\
    """;
  }

  private static List<String> ids(JsonNode status, int count) {
    return status.get("steps").valueStream().limit(count).map(s -> s.get("id").asString()).toList();
  }

  private static List<String> strings(JsonNode array) {
    return array.valueStream().map(JsonNode::asString).toList();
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

    if (reason != null) {
      assertEquals(reason, reply.json().get("reason").asString(), reply.body());
    }
  }
}
