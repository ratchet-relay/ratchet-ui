package com.ratchetrelay.ui.config;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.exception.RatchetException;
import com.ratchetrelay.ui.exception.ConnectErrors;
import com.ratchetrelay.ui.model.certificate.ClientKey;
import com.ratchetrelay.ui.model.cluster.Cluster;

/** Builds a client for a cluster entry and a user's key. Building connects. */
public interface ClientFactory {

    /**
     * Connects.
     *
     * @param cluster the cluster (nodes, server CA, server identity, address map); may be unsaved
     * @param key the user's key and chain
     * @return the client, connected
     * @throws RatchetException when it cannot connect (see {@link ConnectErrors})
     */
    RatchetClient connect(Cluster cluster, ClientKey key);
}
