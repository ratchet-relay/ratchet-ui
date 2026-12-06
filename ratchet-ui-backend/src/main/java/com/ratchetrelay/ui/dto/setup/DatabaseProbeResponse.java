package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.DatabaseProbe;

/** Step 3 test result. */
public record DatabaseProbeResponse(boolean ok, String product, String version, String problem) {

    public static DatabaseProbeResponse of(DatabaseProbe probe) {
        return new DatabaseProbeResponse(
                probe.isOk(),
                probe.product().orElse(null),
                probe.version().orElse(null),
                probe.problem().orElse(null));
    }
}
