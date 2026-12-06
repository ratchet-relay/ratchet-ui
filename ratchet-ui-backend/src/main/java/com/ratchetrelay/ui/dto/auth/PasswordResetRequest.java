package com.ratchetrelay.ui.dto.auth;

/** {@code POST /api/auth/password-reset} input. */
public record PasswordResetRequest(String email) {}
