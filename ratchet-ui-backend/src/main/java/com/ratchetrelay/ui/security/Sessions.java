package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.service.UiAdminService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;

/**
 * Signing a session in: the authorities a user's state gives, and the session's new security
 * context.
 */
public final class Sessions {

  private Sessions() {}

  /**
   * Whether an authentication holds the setup authority.
   *
   * @param authentication the authentication, or null
   * @return true for a setup session
   */
  public static boolean hasSetup(Authentication authentication) {
    return has(authentication, Authorities.SETUP);
  }

  /**
   * Whether an authentication must confirm its e-mail address first: it holds {@link
   * Authorities#EMAIL_CONFIRM}, which {@link #authorities} gives alone.
   *
   * @param authentication the authentication, or null
   * @return true for a session limited to confirming its address
   */
  public static boolean mustConfirmEmail(Authentication authentication) {
    return has(authentication, Authorities.EMAIL_CONFIRM);
  }

  /**
   * Whether an authentication holds an authority.
   *
   * @param authentication the authentication, or null
   * @param authority one of {@link Authorities}
   * @return true when it holds it
   */
  public static boolean has(Authentication authentication, String authority) {
    if (authentication == null) {
      return false;
    }

    for (GrantedAuthority a : authentication.getAuthorities()) {
      if (authority.equals(a.getAuthority())) {
        return true;
      }
    }

    return false;
  }

  /**
   * The user an admin route's lock-out guard protects: the signed-in user, or none for a recovery
   * session (there may be no admin left to protect).
   *
   * @param authentication the authentication of an admin route
   * @return the user, empty for a session holding {@link Authorities#RECOVERY}
   * @throws IllegalStateException when the session is neither signed in nor a recovery session
   */
  public static Optional<Long> guardedUser(Authentication authentication) {
    if (has(authentication, Authorities.RECOVERY)) {
      return Optional.empty();
    }

    return Optional.of(actor(authentication));
  }

  /**
   * The admin making a change through an admin route.
   *
   * @param authentication the authentication of an admin route
   * @return the signed-in user, null for a recovery session that signed in as nobody
   * @throws IllegalStateException when the session is neither signed in nor a recovery session
   */
  public static Long adminId(Authentication authentication) {
    Optional<SessionUser> user = SessionUser.of(authentication);

    if (user.isPresent()) {
      return user.get().id();
    }

    if (has(authentication, Authorities.RECOVERY)) {
      return null;
    }

    throw new IllegalStateException("an admin route without a user");
  }

  /**
   * The recovery run a session acts in: a recovery session's run, or the run of the recovery
   * account's session while it holds {@link Authorities#RECOVERY} ({@link SessionUserFilter} gives
   * it only while that run is the running one).
   *
   * @param authentication the authentication, or null
   * @return the run, empty for any other session
   */
  public static Optional<Long> recoveryRun(Authentication authentication) {
    Optional<RecoverySession> recovery = RecoverySession.of(authentication);

    if (recovery.isPresent()) {
      return Optional.of(recovery.get().runId());
    }

    if (!has(authentication, Authorities.RECOVERY)) {
      return Optional.empty();
    }

    return SessionUser.of(authentication).flatMap(SessionUser::recoveryRunId);
  }

  private static long actor(Authentication authentication) {
    return SessionUser.of(authentication)
        .map(SessionUser::id)
        .orElseThrow(() -> new IllegalStateException("an admin route without a user"));
  }

  /**
   * The authorities of a signed-in user at sign-in. The admin and password-change authorities are
   * worked out at each request after it ({@link SessionUserFilter}).
   *
   * @param state the user's state
   * @param setup whether the session keeps the setup authority
   * @param recovery whether the session is a recovery run's recovery account
   * @return the authorities; none for a disabled user
   */
  public static List<GrantedAuthority> authorities(
      UserState state, boolean setup, boolean recovery) {
    return authorities(state, false, false, false, false, setup, recovery);
  }

  /**
   * The authorities of a signed-in user.
   *
   * @param state the user's state
   * @param mustConfirm whether the user must confirm its e-mail address first: an active or pending
   *     user then holds only {@link Authorities#EMAIL_CONFIRM}
   * @param mustChange whether an admin set the password and the user has not changed it: an active
   *     user then holds {@link Authorities#PASSWORD_CHANGE} instead of {@link Authorities#USER}
   * @param admin whether {@link UiAdminService} names the user: an active user then also holds
   *     {@link Authorities#ADMIN}
   * @param clusterStep whether the user is the first account while the cluster step waits: an
   *     active user then also holds {@link Authorities#CLUSTER_STEP}
   * @param setup whether the session keeps the setup authority
   * @param recovery whether the session is the running recovery's recovery account: an active user
   *     then also holds {@link Authorities#RECOVERY}
   * @return the authorities; none for a disabled user
   */
  public static List<GrantedAuthority> authorities(
      UserState state,
      boolean mustConfirm,
      boolean mustChange,
      boolean admin,
      boolean clusterStep,
      boolean setup,
      boolean recovery) {
    List<GrantedAuthority> out = new ArrayList<>();

    if (mustConfirm && (state == UserState.ACTIVE || state == UserState.PENDING)) {
      out.add(new SimpleGrantedAuthority(Authorities.EMAIL_CONFIRM));
    } else if (state == UserState.ACTIVE && mustChange) {
      out.add(new SimpleGrantedAuthority(Authorities.PASSWORD_CHANGE));
    } else if (state == UserState.ACTIVE) {
      out.add(new SimpleGrantedAuthority(Authorities.USER));

      if (admin) {
        out.add(new SimpleGrantedAuthority(Authorities.ADMIN));
      }

      if (clusterStep) {
        out.add(new SimpleGrantedAuthority(Authorities.CLUSTER_STEP));
      }
    } else if (state == UserState.PENDING) {
      out.add(new SimpleGrantedAuthority(Authorities.PENDING));
    }

    if (setup) {
      out.add(new SimpleGrantedAuthority(Authorities.SETUP));
    }

    if (recovery && state != UserState.DISABLED) {
      out.add(new SimpleGrantedAuthority(Authorities.RECOVERY));
    }

    return out;
  }

  /**
   * The authentication of a signed-in user: the setup authority kept when the session had it; in
   * {@link SignInMode#RECOVERY}, the session's recovery run kept, so it is the run's recovery
   * account.
   *
   * @param user the user, not disabled
   * @param before the session's authentication before the sign-in, or null
   * @param mode the rules the sign-in ran under
   * @return the authentication
   */
  public static Authentication authentication(
      AppUser user, Authentication before, SignInMode mode) {
    Long run = mode == SignInMode.RECOVERY ? recoveryRun(before).orElse(null) : null;
    return UsernamePasswordAuthenticationToken.authenticated(
        new SessionUser(user.id(), user.sessionVersion(), run),
        null,
        authorities(user.state(), hasSetup(before), run != null));
  }

  /**
   * Signs the request's session in as a user: a new session id, the user's authorities, the setup
   * authority kept when the session had it, and in {@link SignInMode#RECOVERY} the recovery run.
   *
   * @param user the user, not disabled
   * @param mode the rules the sign-in ran under
   * @param request the request
   * @param response the response
   * @param contexts where security contexts are kept
   */
  public static void signIn(
      AppUser user,
      SignInMode mode,
      HttpServletRequest request,
      HttpServletResponse response,
      SecurityContextRepository contexts) {
    Authentication before = SecurityContextHolder.getContext().getAuthentication();
    request.getSession(true);
    request.changeSessionId();
    save(authentication(user, before, mode), request, response, contexts);
  }

  /**
   * Keeps the request's session signed in as a user whose session version was just raised (an own
   * password change), so this session stays while the user's other sessions end.
   *
   * @param user the user as it is now
   * @param request the request
   * @param response the response
   * @param contexts where security contexts are kept
   */
  public static void keep(
      AppUser user,
      HttpServletRequest request,
      HttpServletResponse response,
      SecurityContextRepository contexts) {
    Authentication current = SecurityContextHolder.getContext().getAuthentication();
    Long run = SessionUser.of(current).flatMap(SessionUser::recoveryRunId).orElse(null);
    save(
        UsernamePasswordAuthenticationToken.authenticated(
            new SessionUser(user.id(), user.sessionVersion(), run),
            null,
            current == null ? authorities(user.state(), false, false) : current.getAuthorities()),
        request,
        response,
        contexts);
  }

  /**
   * Keeps the recovery account's session signed in as a normal session once its run finished: the
   * run and {@link Authorities#RECOVERY} go.
   *
   * @param request the request
   * @param response the response
   * @param contexts where security contexts are kept
   * @return false when the session is not signed in as a user (then nothing changed)
   */
  public static boolean leaveRecovery(
      HttpServletRequest request,
      HttpServletResponse response,
      SecurityContextRepository contexts) {
    Authentication current = SecurityContextHolder.getContext().getAuthentication();
    Optional<SessionUser> user = SessionUser.of(current);

    if (user.isEmpty()) {
      return false;
    }

    List<GrantedAuthority> kept = new ArrayList<>();

    for (GrantedAuthority a : current.getAuthorities()) {
      if (!Authorities.RECOVERY.equals(a.getAuthority())) {
        kept.add(a);
      }
    }

    SessionUser normal = new SessionUser(user.get().id(), user.get().version());
    save(
        UsernamePasswordAuthenticationToken.authenticated(normal, null, kept),
        request,
        response,
        contexts);
    return true;
  }

  /**
   * Puts an authentication in the current and the stored security context.
   *
   * @param authentication the authentication
   * @param request the request
   * @param response the response
   * @param contexts where security contexts are kept
   */
  static void save(
      Authentication authentication,
      HttpServletRequest request,
      HttpServletResponse response,
      SecurityContextRepository contexts) {
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(authentication);
    SecurityContextHolder.setContext(context);
    contexts.saveContext(context, request, response);
  }
}
