package com.ratchetrelay.ui.user;

import java.io.Serial;

/**
 * A WebAuthn answer that does not check out: challenge, origin, signature, flags, or an unknown
 * passkey.
 */
public final class PasskeyException extends RuntimeException {

    @Serial private static final long serialVersionUID = 1L;

    /**
     * @param message what failed; never a key or a PRF output
     */
    public PasskeyException(String message) {
        super(message);
    }
}
