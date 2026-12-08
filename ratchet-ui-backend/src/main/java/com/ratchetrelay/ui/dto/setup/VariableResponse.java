package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.VariableState;
import com.ratchetrelay.ui.support.ApiNames;
import org.jspecify.annotations.Nullable;

/**
 * A setting held by an environment variable: the variable ({@code name}, null for a property or
 * nothing), whether it holds a value, and {@code source}: {@code file} (the config file names it),
 * {@code default} ({@code RATCHET_UI_...}: preset), {@code property} (preset) or {@code none}.
 * Never the value.
 */
public record VariableResponse(@Nullable String name, boolean set, String source) {

  public static VariableResponse of(VariableState state) {
    return new VariableResponse(
        state.name().orElse(null), state.isSet(), ApiNames.of(state.source()));
  }
}
