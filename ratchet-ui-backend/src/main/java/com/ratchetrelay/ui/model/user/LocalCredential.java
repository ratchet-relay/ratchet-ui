package com.ratchetrelay.ui.model.user;

import java.util.Objects;

/** A local account's credential. Holds the password hash: {@link #toString()} leaves it out. */
public final class LocalCredential {

    private final long userId;
    private final String userName;
    private final String passwordHash;
    private final boolean mustChange;

    /**
     * @param userId its user
     * @param userName the user name, lower case
     * @param passwordHash the hash, with its encoder prefix ({@code {bcrypt}...})
     * @param mustChange whether the user must set a new password at the next sign-in
     */
    public LocalCredential(long userId, String userName, String passwordHash, boolean mustChange) {
        this.userId = userId;
        this.userName = Objects.requireNonNull(userName, "userName");
        this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash");
        this.mustChange = mustChange;
    }

    /**
     * @return its user
     */
    public long userId() {
        return userId;
    }

    /**
     * @return the user name, lower case
     */
    public String userName() {
        return userName;
    }

    /**
     * @return the hash; never shown, logged or audited
     */
    public String passwordHash() {
        return passwordHash;
    }

    /**
     * @return whether the user must set a new password at the next sign-in
     */
    public boolean mustChange() {
        return mustChange;
    }

    @Override
    public String toString() {
        return "LocalCredential{user " + userId + ", " + userName + "}";
    }
}
