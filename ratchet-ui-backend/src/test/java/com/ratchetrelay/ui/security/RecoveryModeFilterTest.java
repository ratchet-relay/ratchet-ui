package com.ratchetrelay.ui.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
  void aRecoverySessionSignsIn() {
    RecoveryModeFilter filter = new RecoveryModeFilter(new FixedRecovery(7L));
    List<String> signIn =
        List.of(
            "GET /api/auth/methods",
            "POST /api/auth/login",
            "POST /api/auth/register",
            "POST /api/auth/passkey",
            "POST /api/auth/passkey/options");

    for (String route : signIn) {
      signInRecovery(7L);
      assertEquals(200, run(filter, route).getStatus(), route);
      SecurityContextHolder.clearContext();
      assertEquals(503, run(filter, route).getStatus(), "no session: " + route);
    }

    // Only the sign-in routes: not the rest of /api/auth.
    signInRecovery(7L);
    assertEquals(503, run(filter, "POST /api/auth/password-reset").getStatus());
    signInRecovery(7L);
    assertEquals(503, run(filter, "POST /api/auth/email/confirm").getStatus());
  }

  @Test
  void theRecoveryAccountGetsWhatBecomingAnAdminNeeds() {
    RecoveryModeFilter filter = new RecoveryModeFilter(new FixedRecovery(7L));
    List<String> served =
        List.of(
            "GET /api/session",
            "PUT /api/session/password",
            "POST /api/session/passkeys/options",
            "PUT /api/session/passphrase",
            "POST /api/session/unlock",
            "GET /api/banners",
            "GET /api/pending",
            "GET /api/clusters",
            "GET /api/clusters/3/certificate",
            "PUT /api/clusters/3/certificate",
            "POST /api/clusters/3/certificate/challenge",
            "GET /api/clusters/3/me",
            "GET /api/recovery",
            "POST /api/recovery/finish",
            "GET /api/admin/providers",
            "POST /api/admin/users/4/enable",
            "POST /api/auth/login");
    List<String> refused =
        List.of(
            "POST /api/clusters",
            "GET /api/clusters/3",
            "DELETE /api/clusters/3/certificate",
            "GET /api/clusters/3/topics",
            "GET /api/clusters/3/issuer",
            "POST /api/banners/recovery/2/dismiss",
            "GET /api/admin/users",
            "GET /api/admin/audit");

    for (String route : served) {
      signInRecoveryAccount(7L);
      assertEquals(200, run(filter, route).getStatus(), route);
    }

    for (String route : refused) {
      signInRecoveryAccount(7L);
      assertEquals(503, run(filter, route).getStatus(), route);
    }
  }

  @Test
  void aSignedInUserOutsideTheRunGetsNothing() {
    RecoveryModeFilter filter = new RecoveryModeFilter(new FixedRecovery(7L));

    // A normal session, and the recovery account of an older run: neither holds this run.
    for (Long runId : new Long[] {null, 6L}) {
      for (String route : List.of("GET /api/session", "POST /api/auth/login", "GET /api/banners")) {
        signInUser(runId, runId != null);
        assertEquals(503, run(filter, route).getStatus(), runId + " " + route);
      }
    }
  }

  @Test
  void theRecoveryAccountStaysOnceTheRunFinished() {
    MockHttpSession session = new MockHttpSession();
    signInUser(7L, false);
    RecoveryModeFilter filter = new RecoveryModeFilter(new FixedRecovery(null));

    assertEquals(200, run(filter, "GET", "/api/clusters", session).getStatus());
    assertFalse(session.isInvalid(), "a signed-in session is not ended here");
    assertTrue(SessionUser.current().isPresent());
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

  /** The run's recovery account: signed in from a recovery session, holding RECOVERY. */
  private static void signInRecoveryAccount(long runId) {
    signInUser(runId, true);
  }

  private static void signInUser(Long runId, boolean recovery) {
    List<SimpleGrantedAuthority> authorities =
        recovery
            ? List.of(
                new SimpleGrantedAuthority(Authorities.USER),
                new SimpleGrantedAuthority(Authorities.RECOVERY))
            : List.of(new SimpleGrantedAuthority(Authorities.USER));
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                new SessionUser(5L, 1, runId), null, authorities));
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
    public void claim(long userId, String client) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Optional<Long> claimedUserId() {
      return runId == null ? Optional.empty() : Optional.of(5L);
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
