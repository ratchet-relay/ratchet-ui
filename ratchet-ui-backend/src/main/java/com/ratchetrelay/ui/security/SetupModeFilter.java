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
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * What the app serves before setup mode ends. The app's static files are always served, so the
 * browser can show the wizard.
 *
 * <p>First: while the UI is blocked (its database or master key cannot be used), only {@code GET
 * /api/setup} answers, every other {@code /api} and sign-in path 503 with the reason.
 *
 * <p>In setup mode, every {@code /api} path but {@code /api/setup}, {@code /api/auth} and {@code
 * /api/session} (signing in, for the first account) answers 503. Once the first account is claimed,
 * {@code /api/setup/**} (all but {@code GET /api/setup} and {@code POST /api/setup/session}) needs
 * a setup session signed in as it: anyone else gets 403 with reason {@code firstAccount}.
 *
 * <p>Once setup mode ends, nothing here: while the first cluster waits (state {@code CLUSTER}),
 * every user signs in and uses the app under the normal rules, and only the first account adds a
 * cluster ({@link Authorities#CLUSTER_STEP}).
 *
 * <p>While recovery runs (which may be while the first cluster waits), {@link RecoveryModeFilter}
 * decides alone: this filter lets every request through. {@code /api/recovery/**} always goes
 * through (it then says recovery is not running).
 *
 * <p>Part of the security filter chain, after {@link SessionUserFilter} and {@link
 * RecoveryModeFilter}, not a bean (a bean would also be registered as a plain servlet filter).
 */
public final class SetupModeFilter extends OncePerRequestFilter {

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

      if (first.isPresent() && !firstAccountSession(first.get())) {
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
   * Before anything else: while blocked, only {@code GET /api/setup} answers (503 with the reason).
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

    return true;
  }

  /** {@code GET /api/setup} and {@code POST /api/setup/session}: open to anyone in setup mode. */
  private static boolean alwaysOpen(String path, String method) {
    return (path.equals("/api/setup") && "GET".equals(method))
        || (path.equals("/api/setup/session") && "POST".equals(method));
  }

  /** Whether the request's session is a setup session signed in as the first account. */
  private static boolean firstAccountSession(long firstUserId) {
    Authentication current = SecurityContextHolder.getContext().getAuthentication();
    return Sessions.hasSetup(current)
        && SessionUser.of(current).map(u -> u.id() == firstUserId).orElse(false);
  }

  private static boolean under(String path, String prefix) {
    return path.equals(prefix) || path.startsWith(prefix + "/");
  }
}
