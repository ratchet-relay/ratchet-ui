package com.ratchetrelay.ui.dto.unlock;

import com.ratchetrelay.ui.model.unlock.UnlockState;

/** The session's unlock state. */
public record UnlockResponse(boolean unlocked, int passkeys, boolean passphrase) {

    public static UnlockResponse of(UnlockState s) {
        return new UnlockResponse(s.unlocked(), s.passkeys(), s.passphrase());
    }
}
