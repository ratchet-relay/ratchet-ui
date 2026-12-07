package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.recovery.RecoveryRun;
import com.ratchetrelay.ui.model.recovery.RecoverySummary;
import com.ratchetrelay.ui.model.recovery.RecoveryTokenCheck;
import java.util.Optional;

/**
 * Recovery from a lockout. A start with {@code ratchet.ui.recovery.enabled} set, once setup is
 * finished, runs recovery: it records a run, prints a recovery token in the log (only its hash is
 * kept, in memory), and the app serves only recovery until the run finishes; set before setup is
 * finished, the switch is ignored with a warning (the setup token serves). The token opens recovery
 * sessions, which see a summary and may fix sign-in through the admin routes. A sign-in from a
 * recovery session claims the run's recovery account, which may then get an admin certificate in.
 * Finishing returns the app to normal at once, and may clear the other UI admins' certificates.
 * Recovery is per instance: its state lives in this instance's memory.
 */
public interface RecoveryService {

  /** Why a request is refused while recovery runs (503, reason {@code recovery}). */
  String REFUSED = "recovery is running: only recovery is served until it finishes";

  /**
   * Whether recovery runs on this instance.
   *
   * @return true from the start until the run finishes
   */
  boolean isRunning();

  /**
   * The running run.
   *
   * @return its id, empty when recovery is not running
   */
  Optional<Long> runId();

  /**
   * Checks a recovery token; failures are counted per client. Audited ({@code recovery.session}).
   *
   * @param token what the operator typed
   * @param client the client address
   * @return the answer
   */
  RecoveryTokenCheck checkToken(String token, String client);

  /**
   * Claims the running run's recovery account, in the sign-in's transaction: a pending or disabled
   * user is made active; in the cluster step the account also becomes the first account (audited
   * {@code recovery.first-account}). The same user again is fine. Audited ({@code recovery.claim})
   * the first time, and whenever it activates the user.
   *
   * @param userId the user signing in
   * @param client the client address, or null
   * @throws RefusedException NOT_RECOVERING; STATE when the run has another recovery account
   */
  void claim(long userId, String client);

  /**
   * The running run's recovery account.
   *
   * @return the user, empty when recovery is not running or nobody claimed it yet
   */
  Optional<Long> claimedUserId();

  /**
   * What a recovery session sees.
   *
   * @return the summary
   * @throws RefusedException NOT_RECOVERING
   */
  RecoverySummary summary();

  /**
   * Finishes the run: records it, audits {@code recovery.finish}, voids the token, and the app
   * serves normally from now on (recovery sessions end at their next request; the recovery
   * account's stays, as a normal session). Clearing deletes every other user's certificate with
   * {@code admin} on {@code *} (uploaded keys and D bindings alike) and ends those users' sessions,
   * audited {@code recovery.clear-admins}.
   *
   * @param clearAdmins whether to clear the other UI admins; null for the setting's default
   * @param client the client address
   * @return the finished run
   * @throws RefusedException NOT_RECOVERING; STATE when clearing is asked and the recovery account
   *     has no current proof of admin on {@code *} (or there is none)
   */
  RecoveryRun finish(Boolean clearAdmins, String client);
}
