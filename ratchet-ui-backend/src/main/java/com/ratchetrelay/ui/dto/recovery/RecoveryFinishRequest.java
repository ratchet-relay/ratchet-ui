package com.ratchetrelay.ui.dto.recovery;

/**
 * {@code POST /api/recovery/finish}.
 *
 * @param clearAdmins whether to clear the other UI admins; left out: the setting's default
 */
public record RecoveryFinishRequest(Boolean clearAdmins) {}
