package com.ratchetrelay.ui.dto.user;

/** {@code PUT /api/admin/users/{id}/password} input. */
public record PasswordSetRequest(String password) {

    @Override
    public String toString() {
        return "PasswordSetRequest{(hidden)}";
    }
}
