package com.ratchetrelay.ui.model.unlock;

/** Whether a session is unlocked, and what its user can unlock with. */
public final class UnlockState {

    private final boolean unlocked;
    private final int passkeys;
    private final boolean passphrase;

    /**
     * @param unlocked the session holds the user's data key
     * @param passkeys the user's passkeys that unlock
     * @param passphrase whether the user has a passphrase
     */
    public UnlockState(boolean unlocked, int passkeys, boolean passphrase) {
        this.unlocked = unlocked;
        this.passkeys = passkeys;
        this.passphrase = passphrase;
    }

    /**
     * @return whether the session holds the user's data key
     */
    public boolean unlocked() {
        return unlocked;
    }

    /**
     * @return the user's passkeys that unlock
     */
    public int passkeys() {
        return passkeys;
    }

    /**
     * @return whether the user has a passphrase
     */
    public boolean passphrase() {
        return passphrase;
    }

    /**
     * @return whether the user has any method that unlocks
     */
    public boolean hasMethod() {
        return passkeys > 0 || passphrase;
    }

    @Override
    public String toString() {
        return "UnlockState{"
                + (unlocked ? "unlocked" : "locked")
                + ", "
                + passkeys
                + " passkeys"
                + (passphrase ? ", passphrase" : "")
                + "}";
    }
}
