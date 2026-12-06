package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.DatabaseServer;

/** Step 3 output: the database the start opened. */
public record DatabaseResponse(String product, String version, String database, String user) {

    public static DatabaseResponse of(DatabaseServer server) {
        return new DatabaseResponse(
                server.product(), server.version(), server.database(), server.user());
    }
}
