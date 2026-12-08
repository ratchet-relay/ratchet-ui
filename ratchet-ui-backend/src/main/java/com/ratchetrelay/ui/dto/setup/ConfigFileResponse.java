package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.ConfigFileState;
import com.ratchetrelay.ui.support.ApiNames;
import org.jspecify.annotations.Nullable;

/**
 * The config file: where it is read and written ({@code path}), whether the UI wrote what the
 * wizard took ({@code written}; else {@code notWrittenBecause}: {@code readOnly} or {@code
 * noFolder}, and it is to be deployed there by hand), whether the file on disk holds it ({@code
 * deployed}: read again each time; setup mode cannot end before), and its text (variable names, the
 * port, whether this app serves HTTPS; never a secret).
 */
public record ConfigFileResponse(
    String path,
    boolean written,
    @Nullable String notWrittenBecause,
    boolean deployed,
    String text) {

  public static ConfigFileResponse of(ConfigFileState state) {
    return new ConfigFileResponse(
        state.path(),
        state.notWritten().isEmpty(),
        state.notWritten().map(ApiNames::of).orElse(null),
        state.deployed(),
        state.text());
  }
}
