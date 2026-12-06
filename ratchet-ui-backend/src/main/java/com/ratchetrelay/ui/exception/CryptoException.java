package com.ratchetrelay.ui.exception;

import java.io.Serial;

/**
 * A master key that is missing, invalid or not the one a value was sealed under, or a sealed value
 * that does not open.
 */
public final class CryptoException extends RuntimeException {

    @Serial private static final long serialVersionUID = 1L;

    /**
     * @param message what failed; never a key or a secret
     */
    public CryptoException(String message) {
        super(message);
    }

    /**
     * @param message what failed; never a key or a secret
     * @param cause the cause
     */
    public CryptoException(String message, Throwable cause) {
        super(message, cause);
    }
}
