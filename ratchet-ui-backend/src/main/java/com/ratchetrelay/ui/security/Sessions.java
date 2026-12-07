package com.ratchetrelay.ui.security;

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
   * @return the authorities; none for a disabled user
   */
  public static List<GrantedAuthority> authorities(UserState state, boolean setup) {
    return authorities(state, false, false, false, false, setup);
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
   * @return the authorities; none for a disabled user
   */
  public static List<GrantedAuthority> authorities(
      UserState state,
      boolean mustConfirm,
      boolean mustChange,
      boolean admin,
      boolean clusterStep,
      boolean setup) {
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

    return out;
  }

  /**
   * The authentication of a signed-in user.
   *
   * @param user the user, not disabled
   * @param setup whether the session keeps the setup authority
   * @return the authentication
   */
  public static Authentication authentication(AppUser user, boolean setup) {
    return UsernamePasswordAuthenticationToken.authenticated(
        new SessionUser(user.id(), user.sessionVersion()), null, authorities(user.state(), setup));
  }

  /**
   * Signs the request's session in as a user: a new session id, the user's authorities, and the
   * setup authority kept when the session had it.
   *
   * @param user the user, not disabled
   * @param request the request
   * @param response the response
   * @param contexts where security contexts are kept
   */
  public static void signIn(
      AppUser user,
      HttpServletRequest request,
      HttpServletResponse response,
      SecurityContextRepository contexts) {
    boolean setup = hasSetup(SecurityContextHolder.getContext().getAuthentication());
    request.getSession(true);
    request.changeSessionId();
    save(authentication(user, setup), request, response, contexts);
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
    save(
        UsernamePasswordAuthenticationToken.authenticated(
            new SessionUser(user.id(), user.sessionVersion()),
            null,
            current == null ? authorities(user.state(), false) : current.getAuthorities()),
        request,
        response,
        contexts);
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
