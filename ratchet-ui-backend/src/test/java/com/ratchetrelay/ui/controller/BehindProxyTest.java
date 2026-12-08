package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeGitHub;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.SignInFixture;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.service.AuditService;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The UI behind a proxy that ends TLS: requests reach it over plain http. Cookies carry {@code
 * Secure} whenever the public URL is https; forwarded headers count only when the operator turns
 * them on.
 */
public class BehindProxyTest {

  private static final String PASSWORD = "correct horse battery";

  @TempDir Path temp;

  private FakeOidcProvider idp;
  private FakeGitHub github;

  @BeforeEach
  void startProviders() {
    idp = FakeOidcProvider.start();
    github = FakeGitHub.start();
  }

  @AfterEach
  void stopProviders() {
    idp.close();
    github.close();
  }

  @Test
  void cookiesAreSecureWhenThePublicUrlIsHttps() {
    Path data = temp.resolve("data");

    try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.plain-http", "true"))) {
      RunningUi.Browser before = ui.freshClient();
      String csrf = before.browse("/api/setup").reply().setCookie("XSRF-TOKEN");
      assertNotNull(csrf);
      assertFalse(csrf.contains("Secure"), "an http public URL (plain HTTP)");
    }

    Map<String, String> https = Map.of("ratchet.ui.public-url", "https://ui.example.com");

    try (RunningUi ui = RunningUi.start(data, https)) {
      RunningUi.Browser after = ui.freshClient();
      String csrfAfter = after.browse("/api/setup").reply().setCookie("XSRF-TOKEN");
      assertTrue(csrfAfter.contains("; Secure"), csrfAfter);
      RunningUi.Reply opened =
          after.post("/api/setup/session", "{\"token\":\"" + ui.token() + "\"}");
      expect(204, opened);
      String session = opened.setCookie("JSESSIONID");
      assertNotNull(session, opened.setCookies().toString());
      assertTrue(session.contains("; Secure"), session);
      assertTrue(session.contains("; HttpOnly"), session);
      assertTrue(session.contains("SameSite=Lax"), "Boot's SameSite kept: " + session);
      expect(200, after.get("/api/setup/environment"));
    }
  }

  @Test
  void forwardedHeadersAreIgnoredByDefault() {
    try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
      setUp(ui);
      RunningUi.Browser forger =
          ui.freshClient()
              .header("X-Forwarded-For", "203.0.113.7")
              .header("X-Forwarded-Proto", "https");
      assertEquals(401, forger.post("/api/auth/login", login("nobody", PASSWORD)).status());
      AuditEvent failed =
          ui.bean(AuditService.class)
              .find(
                  AuditQuery.builder().action("auth.sign-in").outcome(AuditOutcome.FAILED).build())
              .get(0);
      assertEquals(
          "127.0.0.1", failed.client().orElseThrow(), "the forged address is not believed");
    }

    String csrf = xsrfWithForwardedProto(Map.of());
    assertTrue(
        csrf != null && !csrf.contains("Secure"),
        "X-Forwarded-Proto is not trusted either: " + csrf);
  }

  @Test
  void forwardedHeadersCountWhenTheOperatorTurnsThemOn() {
    Map<String, String> properties = new HashMap<>(github.properties());
    properties.put("server.forward-headers-strategy", "native");

    try (RunningUi ui = RunningUi.start(temp.resolve("data"), properties)) {
      setUp(ui);
      RunningUi.Browser first =
          ui.freshClient()
              .header("X-Forwarded-For", "203.0.113.7")
              .header("X-Forwarded-Proto", "https");

      for (int i = 0; i < 5; i++) {
        assertEquals(401, first.post("/api/auth/login", login("nobody" + i, PASSWORD)).status());
      }

      assertEquals(
          429,
          first.post("/api/auth/login", login("root", PASSWORD)).status(),
          "this client is limited");
      RunningUi.Browser second = ui.freshClient().header("X-Forwarded-For", "203.0.113.8");
      expect(200, second.post("/api/auth/login", login("root", PASSWORD)));

      List<AuditEvent> failed =
          ui.bean(AuditService.class)
              .find(
                  AuditQuery.builder().action("auth.sign-in").outcome(AuditOutcome.FAILED).build());
      assertEquals(5, failed.size());

      for (AuditEvent e : failed) {
        assertEquals("203.0.113.7", e.client().orElseThrow());
      }
    }

    String csrf = xsrfWithForwardedProto(Map.of("server.forward-headers-strategy", "native"));
    assertTrue(csrf != null && csrf.contains("; Secure"), "https as the proxy says: " + csrf);
  }

  /**
   * The CSRF cookie of a request saying {@code X-Forwarded-Proto: https} to a UI on plain HTTP with
   * an {@code http://} public URL (over HTTPS every cookie is secure anyway).
   */
  private String xsrfWithForwardedProto(Map<String, String> properties) {
    Map<String, String> plain = new HashMap<>(properties);
    plain.put("ratchet.ui.plain-http", "true");

    try (RunningUi ui = RunningUi.start(temp.resolve("plain"), plain)) {
      return ui.freshClient()
          .header("X-Forwarded-Proto", "https")
          .browse("/api/setup")
          .reply()
          .setCookie("XSRF-TOKEN");
    }
  }

  /** The wizard's steps with the UI's own (https) address as the public URL, then finished. */
  private void setUp(RunningUi ui) {
    SignInFixture.setupThroughMail(ui, idp, github, "open", List.of());
    expect(201, ui.post("/api/setup/first-account", account("root")));
    SignInFixture.finishSetup(ui);
  }

  /** A local account; with mail on (R7) it needs an address. */
  private static String account(String userName) {
    return login(userName, PASSWORD).replace("}", ",\"email\":\"" + userName + "@example.com\"}");
  }

  private static String login(String userName, String password) {
    return "{\"userName\":\"" + userName + "\",\"password\":\"" + password + "\"}";
  }
}
