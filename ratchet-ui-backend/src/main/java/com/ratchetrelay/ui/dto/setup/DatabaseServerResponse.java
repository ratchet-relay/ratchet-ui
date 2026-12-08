package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.DatabaseServer;

/** The database open: server, version, database, user. */
public record DatabaseServerResponse(String product, String version, String database, String user) {

  public static DatabaseServerResponse of(DatabaseServer server) {
    return new DatabaseServerResponse(
        server.product(), server.version(), server.database(), server.user());
  }
}
