package com.ratchetrelay.ui.dto.unlock;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * {@code POST /api/session/unlock} input: {@code passkey} with credential and prf, or {@code
 * passphrase}.
 */
public record UnlockRequest(
    String method,
    @Nullable JsonNode credential,
    @Nullable String prf,
    @Nullable String passphrase) {

  @Override
  public String toString() {
    return "UnlockRequest{method=" + method + ", secrets=(hidden)}";
  }
}
