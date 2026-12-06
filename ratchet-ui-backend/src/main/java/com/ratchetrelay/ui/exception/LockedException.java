package com.ratchetrelay.ui.exception;

import java.io.Serial;
import java.util.List;

/**
 * The session holds no unlocked key, and the call needs one: 423, with what the user can unlock
 * with.
 */
public final class LockedException extends RuntimeException {

    @Serial private static final long serialVersionUID = 1L;

    private final transient List<String> unlockWith;

    /**
     * @param unlockWith what the user has: {@code passkey}, {@code passphrase}
     */
    public LockedException(List<String> unlockWith) {
        super(
                "unlock with "
                        + (unlockWith.size() == 2
                                ? "a passkey or your passphrase"
                                : unlockWith.contains("passkey") ? "a passkey" : "your passphrase")
                        + " first");
        this.unlockWith = List.copyOf(unlockWith);
    }

    /**
     * @return what the user can unlock with
     */
    public List<String> unlockWith() {
        return unlockWith;
    }
}
