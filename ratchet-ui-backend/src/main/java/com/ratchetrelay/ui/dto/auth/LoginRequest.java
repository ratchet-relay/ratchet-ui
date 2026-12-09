package com.ratchetrelay.ui.dto.auth;

/** Local sign-in input: the address the account signs in with, and its password. */
public record LoginRequest(String email, String password) {

  @Override
  public String toString() {
    return "LoginRequest{email=" + email + ", password=(hidden)}";
  }
}
