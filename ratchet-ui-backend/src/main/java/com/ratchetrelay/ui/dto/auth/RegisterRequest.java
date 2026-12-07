package com.ratchetrelay.ui.dto.auth;

import org.jspecify.annotations.Nullable;

/**
 * Local registration input; {@code name} is the name shown, the user name when left out; {@code
 * email} needed while mail is on (a confirmation link goes to it), refused while it is off.
 */
public record RegisterRequest(
    String userName, String password, @Nullable String name, @Nullable String email) {

  @Override
  public String toString() {
    return "RegisterRequest{userName=" + userName + ", password=(hidden)}";
  }
}
