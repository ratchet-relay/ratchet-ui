package com.ratchetrelay.ui.dto.recovery;

/**
 * {@code POST /api/recovery/session}.
 *
 * @param token the recovery token from the log
 */
public record RecoveryTokenRequest(String token) {}
