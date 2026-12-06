package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.exception.RatchetException;
import com.ratchetrelay.ui.config.ClientFactory;
import com.ratchetrelay.ui.config.ClientPool;
import com.ratchetrelay.ui.config.ClusterConnections;
import com.ratchetrelay.ui.exception.ConnectErrors;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.service.ClientCredentialService;
import java.util.function.Function;

/**
 * The {@link ClusterConnections} over the {@link ClientPool}. Every call starts with the checks of
 * {@link ClientCredentialService#check}, which also renews a due session certificate (mode {@code
 * issued}): the pooled client stays, and its next connection presents the new certificate.
 */
public final class ClusterConnectionsImpl implements ClusterConnections {

    private final ClusterRepository clusters;
    private final ClientCredentialService credentials;
    private final ClientFactory factory;
    private final ClientPool pool;

    /**
     * @param clusters the cluster entries
     * @param credentials what each session presents (and the checks at the start of a call)
     * @param factory builds clients
     * @param pool the pool
     */
    public ClusterConnectionsImpl(
            ClusterRepository clusters,
            ClientCredentialService credentials,
            ClientFactory factory,
            ClientPool pool) {
        this.clusters = clusters;
        this.credentials = credentials;
        this.factory = factory;
        this.pool = pool;
    }

    @Override
    public <T> T call(
            long userId, String sessionId, long clusterId, Function<RatchetClient, T> work) {
        credentials.check(userId, sessionId, clusterId);

        try {
            return pool.use(
                    sessionId,
                    userId,
                    clusterId,
                    () -> {
                        Cluster cluster =
                                clusters.find(clusterId)
                                        .orElseThrow(() ->
                                                new RefusedException(
                                                        RefusedException.Reason.NOT_FOUND,
                                                        "no cluster " + clusterId));
                        return factory.connect(
                                cluster, credentials.keyManager(userId, sessionId, cluster));
                    },
                    work);
        } catch (RatchetException e) {
            throw ConnectErrors.map(e, clusterId, userId);
        }
    }
}
