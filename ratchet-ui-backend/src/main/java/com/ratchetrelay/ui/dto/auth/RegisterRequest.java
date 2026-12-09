package com.ratchetrelay.ui.dto.auth;

import org.jspecify.annotations.Nullable;

/**
 * Local registration input. {@code email}: the address the account signs in with, held from now on;
 * a confirmation link goes to it. {@code name}: the name shown, the address when left out.
 */
public record RegisterRequest(String email, String password, @Nullable String name) {

  @Override
  public String toString() {
    return "RegisterRequest{email=" + email + ", password=(hidden)}";
  }
}
