package com.ratchetrelay.ui.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.RunningUi;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The security headers on the app's page and on the API's answers. */
class SecurityHeadersTest {

  /** The page's module script: a built file under {@code /assets/}. */
  private static final Pattern SCRIPT =
      Pattern.compile("<script type=\"module\" crossorigin src=\"(/assets/[^\"]+\\.js)\"");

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
  void builtFilesAreKeptAndThePageIsNot() {
    try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
      RunningUi.Reply page = RunningUi.expect(200, ui.get("/"));
      Matcher script = SCRIPT.matcher(page.body());
      assertTrue(script.find(), "the page names its script: " + page.body());
      assertEquals("no-cache, no-store, max-age=0, must-revalidate", page.header("Cache-Control"));

      RunningUi.Reply file = RunningUi.expect(200, ui.get(script.group(1)));
      assertEquals("max-age=31536000, public, immutable", file.header("Cache-Control"));
      assertNull(file.header("Pragma"));
      assertNull(file.header("Expires"));
      assertSecurityHeaders(file);

      RunningUi.Reply gone = ui.get("/assets/index-gone.js");
      assertEquals(404, gone.status());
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
