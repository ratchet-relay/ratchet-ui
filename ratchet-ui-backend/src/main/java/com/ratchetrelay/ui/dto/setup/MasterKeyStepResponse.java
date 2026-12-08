package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.MasterKeyStep;
import com.ratchetrelay.ui.service.SetupService;
import org.jspecify.annotations.Nullable;

/**
 * The master key step: the key's id ({@code keyId}, 16 hex characters; null when the key given
 * cannot be used), whether it is bound to this install, and the warning about losing it. Never the
 * key.
 */
public record MasterKeyStepResponse(@Nullable String keyId, boolean bound, String warning) {

  public static MasterKeyStepResponse of(MasterKeyStep step) {
    return new MasterKeyStepResponse(
        step.keyId().orElse(null), step.isBound(), SetupService.MASTER_KEY_WARNING);
  }
}
