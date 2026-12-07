package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.exception.SetupException;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.setup.SetupStep;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.SetupService;
import org.springframework.security.core.Authentication;

/**
 * Whether a sign-in may start, and under which rules. Once setup is finished: normal rules. Before:
 * only a setup session signs in, once the steps before the first account are done; then only as the
 * first account (a second user is refused).
 */
public final class SignInGate {

    private final SetupService setup;
    private final AuditService audit;

    public SignInGate(SetupService setup, AuditService audit) {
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
     *     session at the first account step
     */
    public SignInMode mode(Authentication current, String method) {
        if (setup.isDone()) {
            return SignInMode.NORMAL;
        }

        if (!Sessions.hasSetup(current)) {
            throw refuse(
                    method,
                    "setup is not finished: sign in from the setup wizard (the first account step)");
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
