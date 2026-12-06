package com.ratchetrelay.ui.api;

import java.io.Serial;
import java.util.Locale;

/** A request the application refuses: bad input, nothing there, a clash, a value set by a preset, a wrong state. */
public final class RefusedException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Why; each maps to an HTTP status. */
    public enum Reason {
        /** The input is not valid (400). */
        INVALID,
        /** Nothing by that name (404). */
        NOT_FOUND,
        /** Something by that name or of that kind exists (409). */
        EXISTS,
        /** A property or environment variable sets this; the UI does not change it (409). */
        PRESET,
        /** The target is not in a state that allows this, such as approving a user who is not pending (409). */
        STATE,
        /** An admin may not do this to their own account (409). */
        SELF,
        /** This would leave no enabled login method (409). */
        LAST_METHOD,
        /** The user has no local account (409). */
        NO_LOCAL_ACCOUNT,
        /** Another user holds this e-mail address (409). */
        EMAIL_TAKEN,
        /** Mail is off, so this is not available (409). */
        NOT_AVAILABLE,
        /** A link's token is unknown, used or expired: one answer for all three (400). */
        TOKEN_INVALID,
        /** The mail check code is wrong (400). */
        CODE_WRONG,
        /** Too many failures in the last minute (429). */
        LIMITED,
        /** The user has no passkey or passphrase that unlocks (409). */
        NO_UNLOCK_METHOD,
        /** This is the user's last method that unlocks, and stored keys need it (409). */
        LAST_UNLOCK_METHOD,
        /** The PRF output or passphrase does not unlock: one answer for both (400). */
        UNLOCK_FAILED,
        /** A passkey's answer does not check out: challenge, origin, signature, flags, or another user's (400). */
        WEBAUTHN_FAILED;

        /** @return the form in problem details, lower case */
        public String id() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    private final Reason reason;

    /**
     * @param reason  why
     * @param message what to tell the caller; never a secret
     */
    public RefusedException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    /** @return why */
    public Reason reason() {
        return reason;
    }
}
