package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.store.UserRepository;
import com.ratchetrelay.ui.user.AppUser;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * A user as UI admins see it. Times are ISO-8601 in UTC; {@code userName} is the local user name,
 * null without a local account; {@code approvedBy} the admin's user id.
 */
record UserView(
        long id,
        String name,
        String email,
        boolean emailVerified,
        String state,
        String userName,
        List<SessionResponse.MethodView> methods,
        String createdAt,
        Long approvedBy,
        String approvedAt,
        String lastSignInAt,
        boolean mustChangePassword) {

    static UserView of(AppUser user, UserRepository users, LoginMethods loginMethods) {
        Optional<String> userName = users.localUserName(user.id());
        return new UserView(
                user.id(),
                user.displayName(),
                user.email().orElse(null),
                user.emailVerified(),
                user.state().id(),
                userName.orElse(null),
                SessionResponse.methods(user, userName, users, loginMethods),
                user.createdAt().toString(),
                user.approvedBy().orElse(null),
                user.approvedAt().map(Instant::toString).orElse(null),
                user.lastSignInAt().map(Instant::toString).orElse(null),
                userName.isPresent() && users.mustChangePassword(user.id()));
    }
}
