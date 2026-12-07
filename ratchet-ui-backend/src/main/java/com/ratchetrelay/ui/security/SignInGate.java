package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.exception.SetupException;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.model.setup.SetupStep;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.RecoveryService;
import com.ratchetrelay.ui.service.SetupService;
import java.util.Optional;
import org.springframework.security.core.Authentication;

/**
 * Whether a sign-in may start, and under which rules. While recovery runs: only a session of the
 * running recovery (the token's session, or the recovery account's own) signs in, as the run's
 * recovery account ({@link SignInMode#RECOVERY}); anyone else is refused. Once setup is finished:
 * normal rules. In setup mode: only a setup session signs in, once the steps before the first
 * account are done; then only as the first account (a second user is refused). While the cluster
 * step waits (setup mode ended, the token void): any session may sign in, but only as the first
 * account; the sign-in service refuses anyone else ({@link SetupService#CLUSTER_STEP_SIGN_IN}), and
 * makes no new user.
 */
public final class SignInGate {

  private final SetupService setup;
  private final RecoveryService recovery;
  private final AuditService audit;

  public SignInGate(SetupService setup, RecoveryService recovery, AuditService audit) {
    this.setup = setup;
    this.recovery = recovery;
    this.audit = audit;
  }

  /**
   * The rules for a sign-in through a method.
   *
   * @param current the session's authentication before the sign-in, or null
   * @param method the login method's slug (for the audit event)
   * @return the mode
   * @throws SignInRefusedException RECOVERY while recovery runs when this is not a session of the
   *     running recovery; SETUP in setup mode when this is not a setup session at the first account
   *     step
   */
  public SignInMode mode(Authentication current, String method) {
    Optional<Long> run = recovery.runId();

    if (run.isPresent()) {
      if (Sessions.recoveryRun(current).equals(run)) {
        return SignInMode.RECOVERY;
      }

      throw refuse(
          method,
          SignInRefusedException.Reason.RECOVERY,
          "recovery is running: sign in from a recovery session (the recovery token)");
    }

    InstallState state = setup.state();

    if (state == InstallState.DONE) {
      return SignInMode.NORMAL;
    }

    // The first account exists: the sign-in service lets it alone in.
    if (state == InstallState.CLUSTER) {
      return SignInMode.FIRST_ACCOUNT;
    }

    if (!Sessions.hasSetup(current)) {
      throw refuse(
          method,
          SignInRefusedException.Reason.SETUP,
          "setup is not finished: sign in from the setup wizard (the first account step)");
    }

    try {
      setup.requireStepOpen(SetupStep.FIRST_ACCOUNT);
    } catch (SetupException e) {
      throw refuse(method, SignInRefusedException.Reason.SETUP, e.getMessage());
    }

    return SignInMode.FIRST_ACCOUNT;
  }

  private SignInRefusedException refuse(
      String method, SignInRefusedException.Reason reason, String message) {
    audit.record(
        AuditEvent.builder("auth.sign-in", AuditOutcome.DENIED)
            .target(method)
            .error(message)
            .detail("reason", reason.id())
            .build());
    return new SignInRefusedException(reason, message);
  }
}
