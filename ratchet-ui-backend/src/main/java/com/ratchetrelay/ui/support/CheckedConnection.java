package com.ratchetrelay.ui.support;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.ui.model.acl.Rights;
import java.util.Objects;

/** A client connected with an uploaded certificate, and the rights its {@code ACL_LIST} showed. */
public final class CheckedConnection implements AutoCloseable {

    private final RatchetClient client;
    private final Rights rights;

    /**
     * @param client the client, connected
     * @param rights the rights read with it
     */
    public CheckedConnection(RatchetClient client, Rights rights) {
        this.client = Objects.requireNonNull(client, "client");
        this.rights = Objects.requireNonNull(rights, "rights");
    }

    /**
     * @return the client
     */
    public RatchetClient client() {
        return client;
    }

    /**
     * @return the rights
     */
    public Rights rights() {
        return rights;
    }

    /** Closes the client (when it is not handed to the pool). */
    @Override
    public void close() {
        client.close();
    }

    @Override
    public String toString() {
        return "CheckedConnection{" + rights + "}";
    }
}
