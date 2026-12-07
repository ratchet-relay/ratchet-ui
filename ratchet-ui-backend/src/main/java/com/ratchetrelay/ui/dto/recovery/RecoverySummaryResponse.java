package com.ratchetrelay.ui.dto.recovery;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ratchetrelay.ui.dto.user.UserResponse;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.recovery.RecoverySummary;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.UserService;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * {@code GET /api/recovery}. Without a recovery session only {@code running}; with one, the
 * summary. Times are ISO-8601 in UTC.
 *
 * @param running whether recovery runs on this instance
 * @param runId the run
 * @param startedAt when it started
 * @param admins the UI admins
 * @param loginMethods every login method
 * @param registrationMode {@code open} or {@code approval}
 * @param allowedDomains the allowed e-mail domains (empty: any)
 * @param localEmailVerification whether local accounts need a confirmed address
 * @param pendingCount how many users wait for approval
 * @param pending the first 100 of them
 * @param disabledCount how many users are disabled
 * @param disabled the first 100 of them
 * @param clearAdminsDefault whether finishing clears the other UI admins by default
 * @param claimed the run's recovery account, left out before a sign-in claimed it
 * @param claimedIsAdmin whether the recovery account holds a current proof of admin on {@code *}
 *     (finishing may then clear the other UI admins)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RecoverySummaryResponse(
    boolean running,
    @Nullable Long runId,
    @Nullable String startedAt,
    @Nullable List<RecoveryAdminResponse> admins,
    @Nullable List<RecoveryLoginMethodResponse> loginMethods,
    @Nullable String registrationMode,
    @Nullable List<String> allowedDomains,
    @Nullable Boolean localEmailVerification,
    @Nullable Integer pendingCount,
    @Nullable List<UserResponse> pending,
    @Nullable Integer disabledCount,
    @Nullable List<UserResponse> disabled,
    @Nullable Boolean clearAdminsDefault,
    @Nullable UserResponse claimed,
    @Nullable Boolean claimedIsAdmin) {

  /**
   * The answer without a recovery session.
   *
   * @param running whether recovery runs
   * @return the response
   */
  public static RecoverySummaryResponse running(boolean running) {
    return new RecoverySummaryResponse(
        running, null, null, null, null, null, null, null, null, null, null, null, null, null,
        null);
  }

  /**
   * The answer to a recovery session.
   *
   * @param summary the summary
   * @param users the users (their accounts)
   * @param loginMethods the login methods (each user's)
   * @return the response
   */
  public static RecoverySummaryResponse of(
      RecoverySummary summary, UserService users, LoginMethodService loginMethods) {
    List<RecoveryAdminResponse> admins = new ArrayList<>();

    for (RecoverySummary.Admin a : summary.admins()) {
      admins.add(RecoveryAdminResponse.of(a));
    }

    List<RecoveryLoginMethodResponse> methods = new ArrayList<>();

    for (LoginMethod m : summary.loginMethods()) {
      methods.add(RecoveryLoginMethodResponse.of(m));
    }

    return new RecoverySummaryResponse(
        true,
        summary.run().id(),
        summary.run().startedAt().toString(),
        admins,
        methods,
        summary.registration().mode().map(RegistrationMode::id).orElse(null),
        summary.registration().allowedDomains().domains(),
        summary.registration().localEmailVerification(),
        summary.pendingCount(),
        views(summary.pending(), users, loginMethods),
        summary.disabledCount(),
        views(summary.disabled(), users, loginMethods),
        summary.clearAdminsDefault().orElse(null),
        summary.claimed().map(u -> UserResponse.of(users.account(u), loginMethods)).orElse(null),
        summary.claimedIsAdmin());
  }

  private static List<UserResponse> views(
      List<AppUser> list, UserService users, LoginMethodService loginMethods) {
    List<UserResponse> out = new ArrayList<>();

    for (AppUser u : list) {
      out.add(UserResponse.of(users.account(u), loginMethods));
    }

    return out;
  }
}
