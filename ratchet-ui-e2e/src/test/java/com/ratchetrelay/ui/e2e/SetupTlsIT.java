package com.ratchetrelay.ui.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.ratchetrelay.ui.TestServerCertificates;
import com.ratchetrelay.ui.e2e.page.SetupPage;
import com.ratchetrelay.ui.e2e.support.AppApi;
import com.ratchetrelay.ui.e2e.support.Chromium;
import com.ratchetrelay.ui.e2e.support.RunningApp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The packaged jar on plain HTTP until the TLS step: only the token and the TLS step answer; the
 * HTTPS choice switches the running app to HTTPS on the same port (no restart), after which plain
 * HTTP is refused and a new token opens the next setup session.
 */
class SetupTlsIT {

  private static final TestServerCertificates.Issued TLS = TestServerCertificates.localhost();
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final Duration SWITCH = Duration.ofSeconds(30);

  @RegisterExtension
  static final RunningApp APP =
      RunningApp.withNamedVariables(
          Map.of(
              "RATCHET_UI_TLS_ENABLED", "",
              "CORP_TLS_CERT", TLS.certificatePem(),
              "CORP_TLS_KEY", TLS.keyPem()));

  @RegisterExtension static final Chromium CHROMIUM = new Chromium(APP);

  @Test
  void theTlsStepSwitchesTheRunningAppToHttps() {
    Page page = CHROMIUM.page();
    SetupPage.openFromRoot(page);
    String first = APP.setupToken();
    assertEquals(204, AppApi.post(page, "/api/setup/session", Map.of("token", first)).status());
    APIResponse held = page.request().get("/api/setup/database");
    assertEquals(503, held.status(), held.text());
    assertEquals("tls", json(held).get("reason").asString());

    APIResponse chosen =
        AppApi.post(
            page,
            "/api/setup/tls",
            Map.of("certificateVariable", "CORP_TLS_CERT", "keyVariable", "CORP_TLS_KEY"));
    assertEquals(200, chosen.status(), chosen.text());
    String httpsUrl = json(chosen).get("httpsUrl").asString();
    assertEquals(APP.baseUrl().replace("http:", "https:") + "/", httpsUrl);

    Page https = CHROMIUM.pageAt(httpsUrl);
    awaitHttps(https);
    assertEquals(400, page.request().get("/api/setup").status(), "plain HTTP is refused");
    String second = APP.latestSetupToken();
    assertNotEquals(first, second, "a new token after the switch");

    SetupPage.openFromRoot(https);
    assertEquals(204, AppApi.post(https, "/api/setup/session", Map.of("token", second)).status());
    JsonNode step = json(https.request().get("/api/setup/tls"));
    assertTrue(step.get("serving").asBoolean(), step.toString());
    assertEquals("https", step.get("choice").asString());
    assertEquals(200, https.request().get("/api/setup/database").status(), "the next step answers");
  }

  /** Waits until the app answers HTTPS: the switch follows the answer by a second or so. */
  private static void awaitHttps(Page https) {
    Instant until = Instant.now().plus(SWITCH);

    while (Instant.now().isBefore(until)) {
      try {
        if (https.request().get("/api/setup").status() == 200) {
          return;
        }
      } catch (PlaywrightException e) {
        // Not switched yet.
      }

      https.waitForTimeout(250);
    }

    throw new AssertionError("no HTTPS within " + SWITCH);
  }

  private static JsonNode json(APIResponse reply) {
    return JSON.readTree(reply.text());
  }
}
