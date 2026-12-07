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
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * What the app serves while recovery runs on this instance. The app's static files are always
 * served, so the browser can show the recovery page, and so are the OAuth redirect and callback
 * paths (outside {@code /api}; {@link SignInGate} lets only a recovery session sign in). Open to
 * everyone are {@code /api/recovery/**} (the access rules ask a recovery session for all but {@code
 * GET /api/recovery} and {@code POST /api/recovery/session}) and sign-out. Open to a session of the
 * running recovery (the token's, or the recovery account's) are the admin routes that fix sign-in
 * (the login methods, the allowed domains, the settings, the registrations, and enabling and
 * disabling a user) and the sign-in routes ({@code GET /api/auth/methods}, {@code POST
 * /api/auth/login}, {@code /register}, {@code /passkey}, {@code /passkey/options}). Open to the
 * recovery account's session only is what becoming an admin needs: its session ({@code
 * /api/session/**}, its unlock methods included), {@code GET /api/banners}, {@code GET
 * /api/pending}, {@code GET /api/clusters}, and a cluster's certificate (read, upload, the
 * enrollment challenge) and {@code /me}. Everything else answers 503 with reason {@code recovery}.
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
  private static final Pattern CLUSTER_PART =
      Pattern.compile("/api/clusters/[^/]+/(certificate|me)(/.*)?");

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
    }

    String path = request.getRequestURI().substring(request.getContextPath().length());
    boolean api = path.equals("/api") || path.startsWith("/api/");

    if (run.isEmpty() || !api || serves(path, request.getMethod(), run.get())) {
      chain.doFilter(request, response);
      return;
    }

    Problems.write(response, HttpStatus.SERVICE_UNAVAILABLE, RecoveryService.REFUSED, "recovery");
  }

  /** While recovery runs: whether this {@code /api} request is served. */
  private static boolean serves(String path, String method, long runId) {
    if (under(path, "/api/recovery")) {
      return true;
    }

    if (path.equals("/api/session/logout") && "POST".equals(method)) {
      return true;
    }

    Authentication current = SecurityContextHolder.getContext().getAuthentication();

    if (!Sessions.recoveryRun(current).equals(Optional.of(runId))) {
      return false;
    }

    if (fixesSignIn(path, method) || signsIn(path, method)) {
      return true;
    }

    return SessionUser.of(current).isPresent() && toRecoveryAccount(path, method);
  }

  /** The sign-in routes: signing in from a recovery session claims the recovery account. */
  private static boolean signsIn(String path, String method) {
    if ("GET".equals(method)) {
      return path.equals("/api/auth/methods");
    }

    return "POST".equals(method)
        && (path.equals("/api/auth/login")
            || path.equals("/api/auth/register")
            || path.equals("/api/auth/passkey")
            || path.equals("/api/auth/passkey/options"));
  }

  /** What the recovery account's session may use to become an admin. */
  private static boolean toRecoveryAccount(String path, String method) {
    if (under(path, "/api/session")) {
      return true;
    }

    if (path.equals("/api/banners") || path.equals("/api/pending")) {
      return "GET".equals(method);
    }

    if (path.equals("/api/clusters")) {
      return "GET".equals(method);
    }

    if (!CLUSTER_PART.matcher(path).matches()) {
      return false;
    }

    String part = path.substring(path.indexOf('/', "/api/clusters/".length()));

    return switch (part) {
      case "/certificate" -> "GET".equals(method) || "PUT".equals(method);
      case "/certificate/challenge" -> "POST".equals(method);
      case "/me" -> "GET".equals(method);
      default -> false;
    };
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
