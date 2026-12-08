package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.ConfigFileState;
import com.ratchetrelay.ui.support.ApiNames;
import org.jspecify.annotations.Nullable;

/**
 * The config file: where it is read and written ({@code path}), whether the names the wizard took
 * are on disk ({@code written}; else {@code notWrittenBecause}: {@code readOnly} or {@code
 * noFolder}, and it is to be deployed there by hand), and its text (variable names only).
 */
public record ConfigFileResponse(
    String path, boolean written, @Nullable String notWrittenBecause, String text) {

  public static ConfigFileResponse of(ConfigFileState state) {
    return new ConfigFileResponse(
        state.path(),
        state.notWritten().isEmpty(),
        state.notWritten().map(ApiNames::of).orElse(null),
        state.text());
  }
}
