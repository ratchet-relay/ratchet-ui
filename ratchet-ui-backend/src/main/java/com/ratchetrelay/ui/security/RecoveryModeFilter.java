package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.exception.Problems;
import com.ratchetrelay.ui.service.RecoveryService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * What the app serves while recovery runs on this instance. The app's static files are always
 * served, so the browser can show the recovery page. Open to everyone are {@code /api/recovery/**}
 * (the access rules ask a recovery session for all but {@code GET /api/recovery} and {@code POST
 * /api/recovery/session}) and sign-out. Open to a recovery session only are the admin routes that
 * fix sign-in: the login methods, the allowed domains, the settings, the registrations, and
 * enabling and disabling a user. Everything else answers 503 with reason {@code recovery}.
 *
 * <p>A recovery session whose run is no longer the running one (finished, or a run of an earlier
 * start) is ended here, at its next request, whether or not recovery runs.
 *
 * <p>Part of the security filter chain, after {@link SessionUserFilter} and before {@link
 * SetupModeFilter}, which stands aside while recovery runs; not a bean.
 */
public final class RecoveryModeFilter extends OncePerRequestFilter {

  private static final Pattern REGISTRATION =
      Pattern.compile("/api/admin/registrations/[^/]+/(approve|refuse)");
  private static final Pattern USER_STATE =
      Pattern.compile("/api/admin/users/[^/]+/(enable|disable)");

  private final RecoveryService recovery;

  /**
   * @param recovery the recovery service
   */
  public RecoveryModeFilter(RecoveryService recovery) {
    this.recovery = recovery;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Optional<Long> run = recovery.runId();
    Optional<RecoverySession> session =
        RecoverySession.of(SecurityContextHolder.getContext().getAuthentication());

    if (session.isPresent() && (run.isEmpty() || run.get() != session.get().runId())) {
      endSession(request);
      session = Optional.empty();
    }

    String path = request.getRequestURI().substring(request.getContextPath().length());
    boolean api = path.equals("/api") || path.startsWith("/api/");

    if (run.isEmpty() || !api || serves(path, request.getMethod(), session.isPresent())) {
      chain.doFilter(request, response);
      return;
    }

    Problems.write(response, HttpStatus.SERVICE_UNAVAILABLE, RecoveryService.REFUSED, "recovery");
  }

  /** While recovery runs: whether this {@code /api} request is served. */
  private static boolean serves(String path, String method, boolean recoverySession) {
    if (under(path, "/api/recovery")) {
      return true;
    }

    if (path.equals("/api/session/logout")) {
      return "POST".equals(method);
    }

    return recoverySession && fixesSignIn(path, method);
  }

  /** The admin routes a recovery session may use. */
  private static boolean fixesSignIn(String path, String method) {
    if (under(path, "/api/admin/providers")) {
      return true;
    }

    if (path.equals("/api/admin/domains") || path.equals("/api/admin/settings")) {
      return true;
    }

    if (path.equals("/api/admin/registrations")) {
      return "GET".equals(method);
    }

    return "POST".equals(method)
        && (REGISTRATION.matcher(path).matches() || USER_STATE.matcher(path).matches());
  }

  private static void endSession(HttpServletRequest request) {
    SecurityContextHolder.clearContext();
    HttpSession httpSession = request.getSession(false);

    if (httpSession != null) {
      httpSession.invalidate();
    }
  }

  private static boolean under(String path, String prefix) {
    return path.equals(prefix) || path.startsWith(prefix + "/");
  }
}
