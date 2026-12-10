package com.ratchetrelay.ui.dto.auth;

import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.model.unlock.UnlockState;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserAccount;
import com.ratchetrelay.ui.model.user.UserLogin;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.UiAdminService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.Authentication;

/**
 * The signed-in user, as {@code GET /api/session} shows it: who, in which state, through which
 * methods. {@code setup}: the session also holds the setup authority (the wizard's first account).
 * {@code mustChangePassword}: an admin set the password; only {@code PUT /api/session/password}
 * (and this, and sign-out) until it is changed. {@code mustConfirmEmail}: a local account whose
 * address must be confirmed first; only the address routes (and this, and sign-out) until the link
 * is used. {@code admin}: a UI admin ({@code /api/admin}). {@code localEmail}: the address the
 * local account signs in with, confirmed or not; null without a local account. {@code
 * pendingEmail}: a local account's address waiting for its confirmation link ({@code email} is the
 * confirmed one). {@code canAddCluster}: the user may add a cluster: a UI admin, or the first
 * account while the first cluster waits (R8). {@code unlock}: whether this session holds the user's
 * data key, and what the user can unlock with (U3a).
 */
public record SessionResponse(
    long id,
    String name,
    @Nullable String email,
    boolean emailVerified,
    String state,
    @Nullable String localEmail,
    List<SessionLoginMethodResponse> methods,
    boolean setup,
    boolean mustChangePassword,
    boolean mustConfirmEmail,
    boolean admin,
    boolean canAddCluster,
    @Nullable String pendingEmail,
    SessionUnlockResponse unlock) {

  public static SessionResponse of(
      UserAccount account,
      Authentication authentication,
      LoginMethodService loginMethods,
      UiAdminService admins,
      SetupService setup,
      String pendingEmail,
      UnlockState unlock) {
    AppUser user = account.user();
    boolean mustChange = account.mustChangePassword();
    boolean active = user.state() == UserState.ACTIVE && !mustChange;
    boolean admin = active && admins.isAdmin(user.id());
    boolean canAddCluster = admin || (active && setup.addsFirstCluster(user.id()));
    return new SessionResponse(
        user.id(),
        user.displayName(),
        user.email().orElse(null),
        user.emailVerified(),
        user.state().id(),
        account.localEmail().orElse(null),
        methods(account, loginMethods),
        Sessions.hasSetup(authentication),
        mustChange,
        Sessions.mustConfirmEmail(authentication),
        admin,
        canAddCluster,
        pendingEmail,
        SessionUnlockResponse.of(unlock));
  }

  /**
   * The methods a user signs in with: its local account first, then its logins, oldest first.
   *
   * @param account the user
   * @param loginMethods the login methods
   * @return the methods
   */
  public static List<SessionLoginMethodResponse> methods(
      UserAccount account, LoginMethodService loginMethods) {
    List<SessionLoginMethodResponse> methods = new ArrayList<>();

    if (account.localEmail().isPresent()) {
      methods.add(
          new SessionLoginMethodResponse(
              LoginMethod.LOCAL_SLUG,
              LoginMethodKind.LOCAL.id(),
              loginMethods
                  .find(LoginMethod.LOCAL_SLUG)
                  .map(LoginMethod::displayName)
                  .orElse("Email and password")));
    }

    for (UserLogin login : account.logins()) {
      Optional<LoginMethod> method = loginMethods.find(login.method());
      methods.add(
          new SessionLoginMethodResponse(
              login.method(),
              method.map(m -> m.kind().id()).orElse(null),
              method.map(LoginMethod::displayName).orElse(login.method())));
    }

    return methods;
  }
}
