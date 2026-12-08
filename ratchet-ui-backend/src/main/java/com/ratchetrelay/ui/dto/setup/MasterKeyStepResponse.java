package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.MasterKeyStep;
import com.ratchetrelay.ui.service.SetupService;
import org.jspecify.annotations.Nullable;

/**
 * The master key step: the variable, the loaded key's id ({@code keyId}, 16 hex characters) and the
 * file holding it ({@code file}, when given as {@code file:}), whether it is bound to this install,
 * and the warning about losing it. Never the key.
 */
public record MasterKeyStepResponse(
    VariableResponse variable,
    @Nullable String keyId,
    @Nullable String file,
    boolean bound,
    String warning) {

  public static MasterKeyStepResponse of(MasterKeyStep step) {
    return new MasterKeyStepResponse(
        VariableResponse.of(step.variable()),
        step.keyId().orElse(null),
        step.file().orElse(null),
        step.isBound(),
        SetupService.MASTER_KEY_WARNING);
  }
}
