package com.ratchetrelay.ui.model.user;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A user with how it signs in: its local user name, if any, whether it must change its password,
 * and its logins at OIDC providers and GitHub, oldest first.
 */
public final class UserAccount {

    private final AppUser user;
    private final String userName;
    private final boolean mustChangePassword;
    private final List<UserLogin> logins;

    /**
     * @param user the user
     * @param userName its local user name, null without a local account
     * @param mustChangePassword whether it must change its password before anything else
     * @param logins its logins, oldest first
     */
    public UserAccount(
            AppUser user, String userName, boolean mustChangePassword, List<UserLogin> logins) {
        this.user = Objects.requireNonNull(user, "user");
        this.userName = userName;
        this.mustChangePassword = mustChangePassword;
        this.logins = List.copyOf(logins);
    }

    /**
     * @return the user
     */
    public AppUser user() {
        return user;
    }

    /**
     * @return the local user name, empty without a local account
     */
    public Optional<String> userName() {
        return Optional.ofNullable(userName);
    }

    /**
     * @return whether the user must change its password (never without a local account)
     */
    public boolean mustChangePassword() {
        return mustChangePassword;
    }

    /**
     * @return the logins, oldest first
     */
    public List<UserLogin> logins() {
        return logins;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof UserAccount a
                && a.user.equals(user)
                && Objects.equals(a.userName, userName)
                && a.mustChangePassword == mustChangePassword
                && a.logins.equals(logins);
    }

    @Override
    public int hashCode() {
        return Objects.hash(user, userName, mustChangePassword, logins);
    }

    @Override
    public String toString() {
        return "UserAccount{" + user.id() + ", " + logins.size() + " logins}";
    }
}
