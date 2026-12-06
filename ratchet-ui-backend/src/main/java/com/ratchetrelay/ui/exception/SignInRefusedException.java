package com.ratchetrelay.ui.exception;

import java.io.Serial;
import java.util.Locale;
import java.util.Optional;

/** A sign-in or registration refused. The message is for the user; never a secret. */
public final class SignInRefusedException extends RuntimeException {

    @Serial private static final long serialVersionUID = 1L;

    /** Why; the web layer maps each to an HTTP status or a redirect reason. */
    public enum Reason {
        /** A wrong user name or password: the same answer for both (401). */
        WRONG_CREDENTIALS,
        /** Too many failures in the last minute (429). */
        LIMITED,
        /** The user is disabled (403). */
        DISABLED,
        /** The e-mail's domain is not in the allowed list (403). */
        DOMAIN,
        /** The allowed domains need a verified e-mail and the provider gave none (403). */
        EMAIL_NOT_VERIFIED,
        /** Setup is not finished: only the setup session signs in, for the first account (403). */
        SETUP,
        /** The login method is off (403). */
        METHOD_OFF;

        /**
         * @return the form in problem details and redirects, lower case with {@code -}
         */
        public String id() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    private final Reason reason;
    private final Long userId;

    /**
     * @param reason why
     * @param message what to tell the user; never a secret
     */
    public SignInRefusedException(Reason reason, String message) {
        this(reason, message, null);
    }

    public SignInRefusedException(Reason reason, String message, Long userId) {
        super(message);
        this.reason = reason;
        this.userId = userId;
    }

    /**
     * @return the user refused, when known
     */
    public Optional<Long> userId() {
        return Optional.ofNullable(userId);
    }

    /**
     * @return why
     */
    public Reason reason() {
        return reason;
    }
}
