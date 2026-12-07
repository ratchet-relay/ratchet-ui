package com.ratchetrelay.ui.dto.setup;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import org.jspecify.annotations.Nullable;

/**
 * The registration step's output: the mode (null before it is set), its source ({@code builtIn},
 * {@code property} or {@code admin}) and what a reset falls back to ({@code default}, null when no
 * property gives one).
 */
public record RegistrationResponse(
    @Nullable String mode, String source, @JsonProperty("default") @Nullable String defaultValue) {

  public static RegistrationResponse of(Registration r) {
    return new RegistrationResponse(
        r.mode().map(RegistrationMode::id).orElse(null),
        r.modeSetting().source().id(),
        r.modeSetting().fallback().map(RegistrationMode::id).orElse(null));
  }
}
