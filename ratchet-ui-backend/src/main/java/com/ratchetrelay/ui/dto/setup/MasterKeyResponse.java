package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.MasterKeyInfo;
import com.ratchetrelay.ui.service.SetupService;

/**
 * Step 4 output: the key id, where the key comes from, whether step 4 is done, and the warning
 * about losing it. Never the key.
 */
public record MasterKeyResponse(String keyId, String source, boolean keyStored, String warning) {

    public static MasterKeyResponse of(MasterKeyInfo info) {
        return new MasterKeyResponse(
                info.keyId(), info.source(), info.keyStored(), SetupService.MASTER_KEY_WARNING);
    }
}
