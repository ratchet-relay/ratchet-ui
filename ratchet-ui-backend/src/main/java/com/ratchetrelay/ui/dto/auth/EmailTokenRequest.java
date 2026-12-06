package com.ratchetrelay.ui.dto.auth;

/** {@code POST /api/auth/email/confirm} input. */
public record EmailTokenRequest(String token) {

    @Override
    public String toString() {
        return "TokenRequest{(hidden)}";
    }
}
