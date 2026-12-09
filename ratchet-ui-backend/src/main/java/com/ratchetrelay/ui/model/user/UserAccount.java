package com.ratchetrelay.ui.model.user;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A user with how it signs in: its local account's sign-in address, if any, whether it must change
 * its password, and its logins at OIDC providers and GitHub, oldest first.
 */
public final class UserAccount {

  private final AppUser user;
  private final String localEmail;
  private final boolean mustChangePassword;
  private final List<UserLogin> logins;

  /**
   * @param user the user
   * @param localEmail the address its local account signs in with, null without one
   * @param mustChangePassword whether it must change its password before anything else
   * @param logins its logins, oldest first
   */
  public UserAccount(
      AppUser user, String localEmail, boolean mustChangePassword, List<UserLogin> logins) {
    this.user = Objects.requireNonNull(user, "user");
    this.localEmail = localEmail;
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
   * @return the address the local account signs in with, empty without a local account
   */
  public Optional<String> localEmail() {
    return Optional.ofNullable(localEmail);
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
        && Objects.equals(a.localEmail, localEmail)
        && a.mustChangePassword == mustChangePassword
        && a.logins.equals(logins);
  }

  @Override
  public int hashCode() {
    return Objects.hash(user, localEmail, mustChangePassword, logins);
  }

  @Override
  public String toString() {
    return "UserAccount{" + user.id() + ", " + logins.size() + " logins}";
  }
}
