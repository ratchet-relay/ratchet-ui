package com.ratchetrelay.ui.dto.user;

/** {@code PUT /api/session/password} input. */
public record PasswordChangeRequest(String currentPassword, String newPassword) {

    @Override
    public String toString() {
        return "PasswordChangeRequest{(hidden)}";
    }
}
