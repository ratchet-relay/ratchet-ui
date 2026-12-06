package com.ratchetrelay.ui.dto.user;

/** {@code PUT /api/session/email} input. */
public record EmailChangeRequest(String email, String currentPassword) {

    @Override
    public String toString() {
        return "EmailChangeRequest{email=" + email + ", currentPassword=(hidden)}";
    }
}
