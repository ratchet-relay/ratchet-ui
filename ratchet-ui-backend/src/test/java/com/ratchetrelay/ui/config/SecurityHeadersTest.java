package com.ratchetrelay.ui.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ratchetrelay.ui.RunningUi;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The security headers on the app's page and on the API's answers. */
class SecurityHeadersTest {

  @TempDir Path temp;

  @Test
  void thePageAndTheApiCarryTheSecurityHeaders() {
    try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
      RunningUi.Reply page = RunningUi.expect(200, ui.get("/"));
      assertSecurityHeaders(page);
      assertSecurityHeaders(RunningUi.expect(200, ui.get("/api/setup")));
      assertSecurityHeaders(ui.get("/api/session"));
    }
  }

  @Test
  void thePolicyAllowsOnlyTheAppsOwnOrigin() {
    String expected =
        """
        default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; \
        font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self'; \
        form-action 'self'; frame-ancestors 'none'\
        """;
    assertEquals(expected, SecurityConfiguration.CONTENT_SECURITY_POLICY);
  }

  private static void assertSecurityHeaders(RunningUi.Reply reply) {
    assertEquals(
        SecurityConfiguration.CONTENT_SECURITY_POLICY,
        reply.header("Content-Security-Policy"),
        "status " + reply.status());
    assertEquals("no-referrer", reply.header("Referrer-Policy"));
    assertEquals("nosniff", reply.header("X-Content-Type-Options"));
    assertEquals("DENY", reply.header("X-Frame-Options"));
  }
}
