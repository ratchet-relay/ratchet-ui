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
import com.ratchetrelay.ui.service.ClientKeyService;
import java.util.function.Function;

/** The {@link ClusterConnections} over the {@link ClientPool}. */
public final class ClusterConnectionsImpl implements ClusterConnections {

    private final ClusterRepository clusters;
    private final ClientKeyService keys;
    private final ClientFactory factory;
    private final ClientPool pool;

    /**
     * @param clusters the cluster entries
     * @param keys the users' keys
     * @param factory builds clients
     * @param pool the pool
     */
    public ClusterConnectionsImpl(
            ClusterRepository clusters,
            ClientKeyService keys,
            ClientFactory factory,
            ClientPool pool) {
        this.clusters = clusters;
        this.keys = keys;
        this.factory = factory;
        this.pool = pool;
    }

    @Override
    public <T> T call(
            long userId, String sessionId, long clusterId, Function<RatchetClient, T> work) {
        keys.check(userId, sessionId, clusterId);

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
                        return factory.connect(cluster, keys.key(userId, sessionId, clusterId));
                    },
                    work);
        } catch (RatchetException e) {
            throw ConnectErrors.map(e, clusterId, userId);
        }
    }
}
