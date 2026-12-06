package com.ratchetrelay.ui.config;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.exception.RatchetException;
import com.ratchetrelay.ui.crypto.FixedKeyManager;
import com.ratchetrelay.ui.crypto.SessionKeyManager;
import com.ratchetrelay.ui.exception.ConnectErrors;
import com.ratchetrelay.ui.model.cluster.Cluster;
import javax.net.ssl.X509KeyManager;

/**
 * Builds a client for a cluster entry and a key manager that presents the user's certificate: a
 * {@link FixedKeyManager} over a stored key (mode {@code uploaded}), or a {@link SessionKeyManager}
 * over the session's certificates (mode {@code issued}). Building connects.
 */
public interface ClientFactory {

    /**
     * Connects.
     *
     * @param cluster the cluster (nodes, server CA, server identity, address map); may be unsaved
     * @param keys the key manager asked for the client key and chain at each handshake
     * @return the client, connected
     * @throws RatchetException when it cannot connect (see {@link ConnectErrors})
     */
    RatchetClient connect(Cluster cluster, X509KeyManager keys);
}
