package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.store.UserRepository;
import com.ratchetrelay.ui.user.AppUser;
import com.ratchetrelay.ui.user.UnlockState;
import com.ratchetrelay.ui.user.UserLogin;
import com.ratchetrelay.ui.user.UserState;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.security.core.Authentication;

/**
 * The signed-in user, as {@code GET /api/session} shows it: who, in which state, through which
 * methods. {@code setup}: the session also holds the setup authority (wizard step 9). {@code
 * mustChangePassword}: an admin set the password; only {@code PUT /api/session/password} (and this,
 * and sign-out) until it is changed. {@code admin}: a UI admin ({@code /api/admin}). {@code
 * pendingEmail}: a local account's address waiting for its confirmation link ({@code email} is the
 * confirmed one). {@code unlock}: whether this session holds the user's data key, and what the user
 * can unlock with (U3a).
 */
record SessionResponse(
        long id,
        String name,
        String email,
        boolean emailVerified,
        String state,
        String userName,
        List<MethodView> methods,
        boolean setup,
        boolean mustChangePassword,
        boolean admin,
        String pendingEmail,
        UnlockView unlock) {

    static SessionResponse of(
            AppUser user,
            Authentication authentication,
            UserRepository users,
            LoginMethods loginMethods,
            UiAdmins admins,
            String pendingEmail,
            UnlockState unlock) {
        Optional<String> userName = users.localUserName(user.id());
        boolean mustChange = userName.isPresent() && users.mustChangePassword(user.id());
        boolean admin =
                user.state() == UserState.ACTIVE && !mustChange && admins.isAdmin(user.id());
        return new SessionResponse(
                user.id(),
                user.displayName(),
                user.email().orElse(null),
                user.emailVerified(),
                user.state().id(),
                userName.orElse(null),
                methods(user, userName, users, loginMethods),
                Sessions.hasSetup(authentication),
                mustChange,
                admin,
                pendingEmail,
                UnlockView.of(unlock));
    }

    /**
     * The methods a user signs in with: its local account first, then its logins, oldest first.
     *
     * @param user the user
     * @param userName its local user name, if any
     * @param users the users
     * @param loginMethods the login methods
     * @return the methods
     */
    static List<MethodView> methods(
            AppUser user,
            Optional<String> userName,
            UserRepository users,
            LoginMethods loginMethods) {
        List<MethodView> methods = new ArrayList<>();

        if (userName.isPresent()) {
            methods.add(
                    new MethodView(
                            LoginMethod.LOCAL_SLUG,
                            LoginMethodKind.LOCAL.id(),
                            loginMethods
                                    .find(LoginMethod.LOCAL_SLUG)
                                    .map(LoginMethod::displayName)
                                    .orElse("User name and password")));
        }

        for (UserLogin login : users.logins(user.id())) {
            Optional<LoginMethod> method = loginMethods.find(login.method());
            methods.add(
                    new MethodView(
                            login.method(),
                            method.map(m -> m.kind().id()).orElse(null),
                            method.map(LoginMethod::displayName).orElse(login.method())));
        }

        return methods;
    }

    /**
     * The unlock state of the session.
     *
     * @param unlocked the session holds the data key
     * @param passkeys the user's passkeys that unlock
     * @param passphrase whether the user has a passphrase
     */
    record UnlockView(boolean unlocked, int passkeys, boolean passphrase) {

        static UnlockView of(UnlockState s) {
            return new UnlockView(s.unlocked(), s.passkeys(), s.passphrase());
        }
    }

    /** A login method the user signs in with; {@code kind} is null for a method deleted since. */
    record MethodView(String slug, String kind, String name) {}
}
