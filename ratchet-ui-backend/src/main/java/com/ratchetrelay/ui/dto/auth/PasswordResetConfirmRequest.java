package com.ratchetrelay.ui.dto.auth;

/** {@code POST /api/auth/password-reset/confirm} input. */
public record PasswordResetConfirmRequest(String token, String newPassword) {

    @Override
    public String toString() {
        return "ResetConfirmRequest{(hidden)}";
    }
}
