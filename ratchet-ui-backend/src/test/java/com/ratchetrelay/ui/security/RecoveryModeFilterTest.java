package com.ratchetrelay.ui.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.model.recovery.RecoveryRun;
import com.ratchetrelay.ui.model.recovery.RecoverySummary;
import com.ratchetrelay.ui.model.recovery.RecoveryTokenCheck;
import com.ratchetrelay.ui.service.RecoveryService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/** What {@link RecoveryModeFilter} serves while recovery runs, and the sessions it ends. */
public class RecoveryModeFilterTest {

  @AfterEach
  void clear() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void withoutRecoveryEverythingGoesThrough() {
    RecoveryModeFilter filter = new RecoveryModeFilter(new FixedRecovery(null));

    assertEquals(200, run(filter, "GET", "/api/clusters").getStatus());
    assertEquals(200, run(filter, "POST", "/api/admin/users/3/password").getStatus());
  }

  @Test
  void whileRecoveryRunsOnlyItsRoutesAreServed() {
    RecoveryModeFilter filter = new RecoveryModeFilter(new FixedRecovery(7L));

    assertEquals(200, run(filter, "GET", "/api/recovery").getStatus());
    assertEquals(200, run(filter, "POST", "/api/recovery/session").getStatus());
    assertEquals(200, run(filter, "POST", "/api/session/logout").getStatus());
    assertEquals(200, run(filter, "GET", "/index.html").getStatus(), "static files");
    assertEquals(503, run(filter, "GET", "/api/admin/providers").getStatus(), "no session");
    assertEquals(503, run(filter, "GET", "/api/session").getStatus());

    MockHttpServletResponse refused = run(filter, "GET", "/api/clusters");
    assertEquals(503, refused.getStatus());
    assertTrue(contentOf(refused).contains("\"reason\":\"recovery\""));
  }

  @Test
  void aRecoverySessionFixesSignIn() {
    RecoveryModeFilter filter = new RecoveryModeFilter(new FixedRecovery(7L));
    List<String> served =
        List.of(
            "GET /api/admin/providers",
            "PUT /api/admin/providers/corp",
            "DELETE /api/admin/providers/corp",
            "POST /api/admin/providers/corp/test",
            "PUT /api/admin/domains",
            "PUT /api/admin/settings",
            "GET /api/admin/registrations",
            "POST /api/admin/registrations/4/approve",
            "POST /api/admin/registrations/4/refuse",
            "POST /api/admin/users/4/enable",
            "POST /api/admin/users/4/disable");
    List<String> refused =
        List.of(
            "GET /api/admin/users",
            "PUT /api/admin/users/4/password",
            "POST /api/admin/registrations",
            "GET /api/admin/audit",
            "GET /api/admin/smtp",
            "GET /api/session",
            "POST /api/clusters");

    for (String route : served) {
      signInRecovery(7L);
      assertEquals(200, run(filter, route).getStatus(), route);
    }

    for (String route : refused) {
      signInRecovery(7L);
      assertEquals(503, run(filter, route).getStatus(), route);
    }
  }

  @Test
  void aSessionOfAnotherRunEnds() {
    MockHttpSession session = new MockHttpSession();
    signInRecovery(6L);
    RecoveryModeFilter filter = new RecoveryModeFilter(new FixedRecovery(7L));

    assertEquals(503, run(filter, "GET", "/api/admin/providers", session).getStatus());
    assertTrue(session.isInvalid());
    assertNull(SecurityContextHolder.getContext().getAuthentication());

    // Recovery finished: the session ends too, and the request goes on signed out.
    session = new MockHttpSession();
    signInRecovery(7L);
    filter = new RecoveryModeFilter(new FixedRecovery(null));
    assertEquals(200, run(filter, "GET", "/api/admin/providers", session).getStatus());
    assertTrue(session.isInvalid());
    assertNull(SecurityContextHolder.getContext().getAuthentication());
  }

  private static void signInRecovery(long runId) {
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                new RecoverySession(runId),
                null,
                List.of(new SimpleGrantedAuthority(Authorities.RECOVERY))));
  }

  private static MockHttpServletResponse run(RecoveryModeFilter filter, String route) {
    String[] parts = route.split(" ");
    return run(filter, parts[0], parts[1]);
  }

  private static MockHttpServletResponse run(
      RecoveryModeFilter filter, String method, String path) {
    return run(filter, method, path, new MockHttpSession());
  }

  private static MockHttpServletResponse run(
      RecoveryModeFilter filter, String method, String path, MockHttpSession session) {
    MockHttpServletRequest request = new MockHttpServletRequest(method, path);
    request.setSession(session);
    MockHttpServletResponse response = new MockHttpServletResponse();

    try {
      filter.doFilter(request, response, new MockFilterChain());
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }

    return response;
  }

  private static String contentOf(MockHttpServletResponse response) {
    try {
      return response.getContentAsString();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  /** A recovery service that runs a fixed run, or none. */
  private static final class FixedRecovery implements RecoveryService {

    private final Long runId;

    FixedRecovery(Long runId) {
      this.runId = runId;
    }

    @Override
    public boolean isRunning() {
      return runId != null;
    }

    @Override
    public Optional<Long> runId() {
      return Optional.ofNullable(runId);
    }

    @Override
    public RecoveryTokenCheck checkToken(String token, String client) {
      throw new UnsupportedOperationException();
    }

    @Override
    public RecoverySummary summary() {
      throw new UnsupportedOperationException();
    }

    @Override
    public RecoveryRun finish(Boolean clearAdmins, String client) {
      throw new UnsupportedOperationException();
    }
  }
}
