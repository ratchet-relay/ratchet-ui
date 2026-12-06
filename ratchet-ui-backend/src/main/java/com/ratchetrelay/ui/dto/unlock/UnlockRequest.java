package com.ratchetrelay.ui.dto.unlock;

import tools.jackson.databind.JsonNode;

/**
 * {@code POST /api/session/unlock} input: {@code passkey} with credential and prf, or {@code
 * passphrase}.
 */
public record UnlockRequest(String method, JsonNode credential, String prf, String passphrase) {

    @Override
    public String toString() {
        return "UnlockRequest{method=" + method + ", secrets=(hidden)}";
    }
}
