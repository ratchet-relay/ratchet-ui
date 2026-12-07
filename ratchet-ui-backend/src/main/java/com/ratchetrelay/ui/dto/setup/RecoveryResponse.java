package com.ratchetrelay.ui.dto.setup;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ratchetrelay.ui.model.setting.SettingValue;

/**
 * The recovery step's output: the value (null before it is set), its source ({@code built-in},
 * {@code property} or {@code admin}) and what a reset falls back to ({@code default}, null when no
 * property gives one).
 */
public record RecoveryResponse(
        Boolean clearAdminsByDefault,
        String source,
        @JsonProperty("default") Boolean defaultValue) {

    public static RecoveryResponse of(SettingValue<Boolean> s) {
        return new RecoveryResponse(
                s.value().orElse(null), s.source().id(), s.fallback().orElse(null));
    }
}
