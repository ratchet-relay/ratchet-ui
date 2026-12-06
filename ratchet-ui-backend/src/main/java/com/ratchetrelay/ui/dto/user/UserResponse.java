package com.ratchetrelay.ui.dto.user;

import com.ratchetrelay.ui.dto.auth.SessionLoginMethodResponse;
import com.ratchetrelay.ui.dto.auth.SessionResponse;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserAccount;
import com.ratchetrelay.ui.service.LoginMethodService;
import java.time.Instant;
import java.util.List;

/**
 * A user as UI admins see it. Times are ISO-8601 in UTC; {@code userName} is the local user name,
 * null without a local account; {@code approvedBy} the admin's user id.
 */
public record UserResponse(
        long id,
        String name,
        String email,
        boolean emailVerified,
        String state,
        String userName,
        List<SessionLoginMethodResponse> methods,
        String createdAt,
        Long approvedBy,
        String approvedAt,
        String lastSignInAt,
        boolean mustChangePassword) {

    public static UserResponse of(UserAccount account, LoginMethodService loginMethods) {
        AppUser user = account.user();
        return new UserResponse(
                user.id(),
                user.displayName(),
                user.email().orElse(null),
                user.emailVerified(),
                user.state().id(),
                account.userName().orElse(null),
                SessionResponse.methods(account, loginMethods),
                user.createdAt().toString(),
                user.approvedBy().orElse(null),
                user.approvedAt().map(Instant::toString).orElse(null),
                user.lastSignInAt().map(Instant::toString).orElse(null),
                account.mustChangePassword());
    }
}
