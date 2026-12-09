package com.ratchetrelay.ui.dto.setup;

import org.jspecify.annotations.Nullable;

/**
 * The first account step's input: a local account. {@code email}: the address it signs in with; a
 * confirmation link goes to it. {@code name}: the name shown, the address when left out.
 */
public record FirstAccountRequest(String email, String password, @Nullable String name) {

  @Override
  public String toString() {
    return "FirstAccountRequest{email=" + email + ", password=(hidden)}";
  }
}
