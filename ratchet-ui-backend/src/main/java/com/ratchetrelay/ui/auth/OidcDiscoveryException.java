package com.ratchetrelay.ui.auth;

import java.io.Serial;

/** A discovery document that cannot be read, or does not fit its issuer. */
public final class OidcDiscoveryException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * @param message what went wrong
     * @param cause   the cause, or null
     */
    public OidcDiscoveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
