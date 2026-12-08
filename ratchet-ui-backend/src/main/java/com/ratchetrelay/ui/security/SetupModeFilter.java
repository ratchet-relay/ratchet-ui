package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.exception.Problems;
import com.ratchetrelay.ui.model.setup.Blocked;
import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.service.RecoveryService;
import com.ratchetrelay.ui.service.SetupService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * What the app serves before setup is finished, in its two phases. The app's static files are
 * always served, so the browser can show the wizard and the cluster step.
 *
 * <p>First: while the UI is blocked (its database or master key in force cannot be used), only
 * {@code GET /api/setup} answers, every other {@code /api} and sign-in path 503 with the reason;
 * while the TLS step waits (setup mode, neither HTTPS served nor HTTP chosen), only {@code GET
 * /api/setup}, {@code POST /api/setup/session} and {@code /api/setup/tls/**} answer, the others 503
 * {@code tls}; while the database is not open yet, only {@code /api/setup/**} answers, the others
 * 503 {@code noDatabase}.
 *
 * <p>In setup mode, every {@code /api} path but {@code /api/setup}, {@code /api/auth} and {@code
 * /api/session} (signing in, for the first account) answers 503. Once the first account is claimed,
 * {@code /api/setup/**} (all but {@code GET /api/setup} and {@code POST /api/setup/session}) needs
 * a setup session signed in as it: anyone else gets 403 with reason {@code firstAccount}.
 *
 * <p>While the cluster step waits (setup mode ended), the gate: open to everyone are {@code GET
 * /api/setup}, {@code GET /api/auth/methods}, the sign-in routes ({@link SignInGate} lets only the
 * first account in), registration (refused there) and sign-out; open to the first account's session
 * only are its session ({@code /api/session/**}), {@code GET /api/banners}, {@code GET
 * /api/pending} and what adding a cluster needs under {@code /api/clusters}. Everything else, and
 * those for anyone else, answers 503 with reason {@code clusterStep}.
 *
 * <p>While recovery runs (which may be during the cluster step), {@link RecoveryModeFilter} decides
 * alone: this filter lets every request through. {@code /api/recovery/**} always goes through (it
 * then says recovery is not running).
 *
 * <p>Part of the security filter chain, after {@link SessionUserFilter} and {@link
 * RecoveryModeFilter}, not a bean (a bean would also be registered as a plain servlet filter).
 */
public final class SetupModeFilter extends OncePerRequestFilter {

  private static final Pattern CLUSTER = Pattern.compile("/api/clusters/[^/]+");
  private static final Pattern CLUSTER_PART =
      Pattern.compile("/api/clusters/[^/]+/(issuer|certificate|me)(/.*)?");

  private final SetupService setup;
  private final RecoveryService recovery;

  /**
   * @param setup the setup service
   * @param recovery the recovery service
   */
  public SetupModeFilter(SetupService setup, RecoveryService recovery) {
    this.setup = setup;
    this.recovery = recovery;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String path = request.getRequestURI().substring(request.getContextPath().length());
    boolean api = path.equals("/api") || path.startsWith("/api/");

    boolean guarded = api || under(path, "/oauth2") || under(path, "/login/oauth2");

    if (guarded && !usable(path, request.getMethod(), response)) {
      return;
    }

    // Recovery's routes answer in every state: without recovery they only say it is not running.
    boolean decides = api && !recovery.isRunning() && !under(path, "/api/recovery");
    InstallState state = decides ? setup.state() : InstallState.DONE;

    if (state == InstallState.CLUSTER) {
      if (!clusterStepServes(path, request.getMethod())) {
        Problems.write(
            response,
            HttpStatus.SERVICE_UNAVAILABLE,
            SetupService.CLUSTER_STEP_REFUSED,
            "clusterStep");
        return;
      }

      chain.doFilter(request, response);
      return;
    }

    if (state == InstallState.SETUP) {
      boolean open =
          under(path, "/api/setup") || under(path, "/api/auth") || under(path, "/api/session");

      if (!open) {
        Problems.write(response, HttpStatus.SERVICE_UNAVAILABLE, "setup is not finished");
        return;
      }

      Optional<Long> first =
          under(path, "/api/setup") && !alwaysOpen(path, request.getMethod())
              ? setup.firstUserId()
              : Optional.empty();

      if (first.isPresent() && !firstAccountSession(first.get(), true)) {
        Problems.write(
            response,
            HttpStatus.FORBIDDEN,
            "the first account exists: sign in as it in a setup session",
            "firstAccount");
        return;
      }
    }

    chain.doFilter(request, response);
  }

  /**
   * Before anything else: while blocked, only {@code GET /api/setup} answers (503 with the reason);
   * while the TLS step waits, the token and the TLS step (503 {@code tls}); while the database is
   * not open yet, only {@code /api/setup/**} (503 {@code noDatabase}).
   */
  private boolean usable(String path, String method, HttpServletResponse response)
      throws IOException {
    Optional<Blocked> blocked = setup.blocked();

    if (blocked.isPresent()) {
      if (path.equals("/api/setup") && "GET".equals(method)) {
        return true;
      }

      Problems.write(
          response,
          HttpStatus.SERVICE_UNAVAILABLE,
          "the UI cannot use its database or master key: see its log",
          Problems.reason(blocked.get()));
      return false;
    }

    if (!alwaysOpen(path, method) && !under(path, "/api/setup/tls") && setup.tlsPending()) {
      Problems.write(response, HttpStatus.SERVICE_UNAVAILABLE, SetupService.TLS_REFUSED, "tls");
      return false;
    }

    if (setup.isDatabaseOpen() || under(path, "/api/setup")) {
      return true;
    }

    Problems.write(
        response,
        HttpStatus.SERVICE_UNAVAILABLE,
        "the database is not open yet: setup's database step opens it",
        "noDatabase");
    return false;
  }

  /** While the cluster step waits: whether this request is served. */
  private boolean clusterStepServes(String path, String method) {
    if (toEveryone(path, method)) {
      return true;
    }

    if (!toFirstAccount(path, method)) {
      return false;
    }

    Optional<Long> first = setup.firstUserId();
    return first.isPresent() && firstAccountSession(first.get(), false);
  }

  /** Open to everyone while the cluster step waits. */
  private static boolean toEveryone(String path, String method) {
    if ("GET".equals(method)) {
      return path.equals("/api/setup") || path.equals("/api/auth/methods");
    }

    return "POST".equals(method)
        && (path.equals("/api/auth/login")
            || path.equals("/api/auth/register")
            || path.equals("/api/auth/passkey")
            || path.equals("/api/auth/passkey/options")
            || path.equals("/api/session/logout"));
  }

  /** Open to the first account's session while the cluster step waits. */
  private static boolean toFirstAccount(String path, String method) {
    if (under(path, "/api/session")) {
      return true;
    }

    if (path.equals("/api/banners") || path.equals("/api/pending")) {
      return "GET".equals(method);
    }

    if (path.equals("/api/clusters")) {
      return "GET".equals(method) || "POST".equals(method);
    }

    if (CLUSTER.matcher(path).matches()) {
      return "GET".equals(method) || "PUT".equals(method) || "DELETE".equals(method);
    }

    if (!CLUSTER_PART.matcher(path).matches()) {
      return false;
    }

    String part = path.substring(path.indexOf('/', "/api/clusters/".length()));

    return switch (part) {
      case "/issuer" -> "GET".equals(method) || "PUT".equals(method);
      case "/issuer/rekey", "/certificate/challenge" -> "POST".equals(method);
      case "/issuer/waiting" -> "DELETE".equals(method);
      case "/certificate" -> "GET".equals(method) || "PUT".equals(method);
      case "/me" -> "GET".equals(method);
      default -> false;
    };
  }

  /** {@code GET /api/setup} and {@code POST /api/setup/session}: open to anyone in setup mode. */
  private static boolean alwaysOpen(String path, String method) {
    return (path.equals("/api/setup") && "GET".equals(method))
        || (path.equals("/api/setup/session") && "POST".equals(method));
  }

  /**
   * Whether the request's session is signed in as the first account.
   *
   * @param setupSession whether it must also be a setup session
   */
  private static boolean firstAccountSession(long firstUserId, boolean setupSession) {
    Authentication current = SecurityContextHolder.getContext().getAuthentication();
    return (!setupSession || Sessions.hasSetup(current))
        && SessionUser.of(current).map(u -> u.id() == firstUserId).orElse(false);
  }

  private static boolean under(String path, String prefix) {
    return path.equals(prefix) || path.startsWith(prefix + "/");
  }
}
