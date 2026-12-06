package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.audit.AuditEvent;
import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.audit.AuditOutcome;
import com.ratchetrelay.ui.setup.SetupException;
import com.ratchetrelay.ui.setup.SetupService;
import com.ratchetrelay.ui.setup.SetupStep;
import com.ratchetrelay.ui.user.SignInMode;
import com.ratchetrelay.ui.user.SignInRefusedException;
import org.springframework.security.core.Authentication;

/**
 * Whether a sign-in may start, and under which rules. Once setup is finished: normal rules. Before:
 * only a setup session signs in, once steps 2 to 8 are done (wizard step 9, the first account).
 */
final class SignInGate {

    private final SetupService setup;
    private final AuditLog audit;

    SignInGate(SetupService setup, AuditLog audit) {
        this.setup = setup;
        this.audit = audit;
    }

    /**
     * The rules for a sign-in through a method.
     *
     * @param current the session's authentication before the sign-in, or null
     * @param method the login method's slug (for the audit event)
     * @return the mode
     * @throws SignInRefusedException SETUP when setup is not finished and this is not a setup
     *     session at step 9
     */
    SignInMode mode(Authentication current, String method) {
        if (setup.isDone()) {
            return SignInMode.NORMAL;
        }

        if (!Sessions.hasSetup(current)) {
            throw refuse(method, "setup is not finished: sign in from the setup wizard (step 9)");
        }

        try {
            setup.requireStepOpen(SetupStep.FIRST_ACCOUNT);
        } catch (SetupException e) {
            throw refuse(method, e.getMessage());
        }

        return SignInMode.FIRST_ACCOUNT;
    }

    private SignInRefusedException refuse(String method, String message) {
        audit.record(
                AuditEvent.builder("auth.sign-in", AuditOutcome.DENIED)
                        .target(method)
                        .error(message)
                        .detail("reason", SignInRefusedException.Reason.SETUP.id())
                        .build());
        return new SignInRefusedException(SignInRefusedException.Reason.SETUP, message);
    }
}
