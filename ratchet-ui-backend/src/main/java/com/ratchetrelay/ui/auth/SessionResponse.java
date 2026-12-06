package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.store.UserRepository;
import com.ratchetrelay.ui.user.AppUser;
import com.ratchetrelay.ui.user.UserLogin;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The signed-in user, as {@code GET /api/session} shows it: who, in which state, through which methods.
 * {@code setup}: the session also holds the setup authority (wizard step 8).
 */
record SessionResponse(long id, String name, String email, boolean emailVerified, String state, String userName,
                       List<MethodView> methods, boolean setup) {

    static SessionResponse of(AppUser user, boolean setup, UserRepository users, LoginMethods loginMethods) {
        List<MethodView> methods = new ArrayList<>();
        Optional<String> userName = users.localUserName(user.id());
        if (userName.isPresent()) {
            methods.add(new MethodView(LoginMethod.LOCAL_SLUG, LoginMethodKind.LOCAL.id(),
                loginMethods.find(LoginMethod.LOCAL_SLUG).map(LoginMethod::displayName).orElse("User name and password")));
        }
        for (UserLogin login : users.logins(user.id())) {
            Optional<LoginMethod> method = loginMethods.find(login.method());
            methods.add(new MethodView(login.method(), method.map(m -> m.kind().id()).orElse(null),
                method.map(LoginMethod::displayName).orElse(login.method())));
        }
        return new SessionResponse(user.id(), user.displayName(), user.email().orElse(null), user.emailVerified(),
            user.state().id(), userName.orElse(null), methods, setup);
    }

    /** A login method the user signs in with; {@code kind} is null for a method deleted since. */
    record MethodView(String slug, String kind, String name) {
    }
}
