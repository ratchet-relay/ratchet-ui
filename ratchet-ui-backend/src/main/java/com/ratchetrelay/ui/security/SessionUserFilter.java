package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.service.RecoveryService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.UiAdminService;
import com.ratchetrelay.ui.service.UserService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Keeps a signed-in session in step with its user, at each request: a user disabled or gone, or a
 * session version raised since the sign-in (a password reset or change), ends the session (the
 * request goes on signed out); otherwise the session gets the authorities of the user as it is now:
 * its state, whether it must confirm its e-mail address (local accounts need one), whether it must
 * change its password (an admin set it), whether {@link UiAdminService} names it, and whether it is
 * the first account while the first cluster waits ({@link Authorities#CLUSTER_STEP}); a setup
 * session keeps its setup authority only in setup mode, and one that never signed in ends with it.
 * A session that signed in from a recovery session holds {@link Authorities#RECOVERY} while that
 * run is the running one and its user is the run's recovery account; it then skips the e-mail
 * confirmation (mail may be what is broken; the token is the proof). Part of the security filter
 * chain, not a bean.
 */
public final class SessionUserFilter extends OncePerRequestFilter {

  private final UserService users;
  private final UiAdminService admins;
  private final SecurityContextRepository contexts;
  private final SetupService setup;
  private final RecoveryService recovery;

  public SessionUserFilter(
      UserService users,
      UiAdminService admins,
      SecurityContextRepository contexts,
      SetupService setup,
      RecoveryService recovery) {
    this.users = users;
    this.admins = admins;
    this.contexts = contexts;
    this.setup = setup;
    this.recovery = recovery;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Authentication current = SecurityContextHolder.getContext().getAuthentication();
    Optional<SessionUser> signedIn = SessionUser.of(current);

    if (signedIn.isPresent()) {
      Optional<AppUser> user = users.find(signedIn.get().id());

      if (user.isEmpty()
          || user.get().state() == UserState.DISABLED
          || user.get().sessionVersion() != signedIn.get().version()) {
        end(request);
      } else {
        InstallState state = setup.state();
        boolean inSetup = Sessions.hasSetup(current) && state == InstallState.SETUP;
        long id = user.get().id();
        boolean active = user.get().state() == UserState.ACTIVE;
        boolean recovering = recoveryAccount(signedIn.get());
        boolean mustConfirm = !recovering && users.mustConfirmEmail(id);
        boolean mustChange = active && !mustConfirm && users.mustChangePassword(id);
        boolean admin = active && !mustConfirm && !mustChange && admins.isAdmin(id);
        boolean clusterStep = setup.addsFirstCluster(id);
        List<GrantedAuthority> expected =
            Sessions.authorities(
                user.get().state(),
                mustConfirm,
                mustChange,
                admin,
                clusterStep,
                inSetup,
                recovering);

        if (!names(expected).equals(names(current.getAuthorities()))) {
          Sessions.save(
              UsernamePasswordAuthenticationToken.authenticated(signedIn.get(), null, expected),
              request,
              response,
              contexts);
        }
      }
    } else if (Sessions.hasSetup(current) && setup.state() != InstallState.SETUP) {
      // A setup session that never signed in ends with setup mode: its token is void.
      end(request);
    }

    chain.doFilter(request, response);
  }

  /** Ends the session: the request goes on signed out. */
  private static void end(HttpServletRequest request) {
    SecurityContextHolder.clearContext();
    HttpSession session = request.getSession(false);

    if (session != null) {
      session.invalidate();
    }
  }

  /** Whether the session is the running recovery's recovery account. */
  private boolean recoveryAccount(SessionUser user) {
    Optional<Long> run = user.recoveryRunId();

    if (run.isEmpty() || !run.equals(recovery.runId())) {
      return false;
    }

    return recovery.claimedUserId().map(claimed -> claimed == user.id()).orElse(false);
  }

  private static Set<String> names(Iterable<? extends GrantedAuthority> authorities) {
    Set<String> out = new HashSet<>();

    for (GrantedAuthority a : authorities) {
      out.add(a.getAuthority());
    }

    return out;
  }
}
