package com.ratchetrelay.ui.dto.user;

import com.ratchetrelay.ui.dto.auth.SessionLoginMethodResponse;
import com.ratchetrelay.ui.dto.auth.SessionResponse;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserAccount;
import com.ratchetrelay.ui.service.LoginMethodService;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A user as UI admins see it. Times are ISO-8601 in UTC; {@code localEmail} is the address the
 * local account signs in with, confirmed or not, null without a local account; {@code approvedBy}
 * the admin's user id.
 */
public record UserResponse(
    long id,
    String name,
    @Nullable String email,
    boolean emailVerified,
    String state,
    @Nullable String localEmail,
    List<SessionLoginMethodResponse> methods,
    String createdAt,
    @Nullable Long approvedBy,
    @Nullable String approvedAt,
    @Nullable String lastSignInAt,
    boolean mustChangePassword) {

  public static UserResponse of(UserAccount account, LoginMethodService loginMethods) {
    AppUser user = account.user();
    return new UserResponse(
        user.id(),
        user.displayName(),
        user.email().orElse(null),
        user.emailVerified(),
        user.state().id(),
        account.localEmail().orElse(null),
        SessionResponse.methods(account, loginMethods),
        user.createdAt().toString(),
        user.approvedBy().orElse(null),
        user.approvedAt().map(Instant::toString).orElse(null),
        user.lastSignInAt().map(Instant::toString).orElse(null),
        account.mustChangePassword());
  }
}
