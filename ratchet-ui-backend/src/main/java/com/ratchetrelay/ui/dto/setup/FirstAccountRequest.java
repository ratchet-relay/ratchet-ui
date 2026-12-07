package com.ratchetrelay.ui.dto.setup;

import org.jspecify.annotations.Nullable;

/**
 * The first account step's input: a local account; {@code name} is the name shown, the user name
 * when left out; {@code email} needed while mail is on (a confirmation link goes to it), refused
 * while it is off.
 */
public record FirstAccountRequest(
    String userName, String password, @Nullable String name, @Nullable String email) {

  @Override
  public String toString() {
    return "FirstAccountRequest{userName=" + userName + ", password=(hidden)}";
  }
}
