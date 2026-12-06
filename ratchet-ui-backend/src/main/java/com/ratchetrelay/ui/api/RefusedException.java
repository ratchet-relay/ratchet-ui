package com.ratchetrelay.ui.api;

import java.io.Serial;
import java.util.Locale;

/** A request the application refuses: bad input, nothing there, a clash, or a value set by a preset. */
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
        PRESET;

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
