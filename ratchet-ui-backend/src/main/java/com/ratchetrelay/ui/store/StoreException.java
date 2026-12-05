package com.ratchetrelay.ui.store;

import java.io.Serial;

/** The database cannot be opened, migrated or read. */
public final class StoreException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * @param message what failed
     * @param cause   the cause
     */
    public StoreException(String message, Throwable cause) {
        super(message, cause);
    }
}
