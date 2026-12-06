package com.ratchetrelay.ui.dto.auth;

import com.ratchetrelay.ui.model.unlock.UnlockState;

/**
 * The unlock state of the session.
 *
 * @param unlocked the session holds the data key
 * @param passkeys the user's passkeys that unlock
 * @param passphrase whether the user has a passphrase
 */
public record SessionUnlockResponse(boolean unlocked, int passkeys, boolean passphrase) {

    static SessionUnlockResponse of(UnlockState s) {
        return new SessionUnlockResponse(s.unlocked(), s.passkeys(), s.passphrase());
    }
}
