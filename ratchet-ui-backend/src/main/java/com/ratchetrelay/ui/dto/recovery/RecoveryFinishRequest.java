package com.ratchetrelay.ui.dto.recovery;

import org.jspecify.annotations.Nullable;

/**
 * {@code POST /api/recovery/finish}.
 *
 * @param clearAdmins whether to clear the other UI admins; left out: the setting's default
 */
public record RecoveryFinishRequest(@Nullable Boolean clearAdmins) {}
