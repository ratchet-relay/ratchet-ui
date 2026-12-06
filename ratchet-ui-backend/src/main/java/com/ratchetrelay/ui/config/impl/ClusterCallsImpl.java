package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.exception.RatchetException;
import com.ratchetrelay.ui.config.ClusterCalls;
import com.ratchetrelay.ui.config.ClusterConnections;
import com.ratchetrelay.ui.exception.ClusterErrors;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.service.RightsService;
import java.util.function.Function;

/** The {@link ClusterCalls} over {@link ClusterConnections} and {@link RightsService}. */
public final class ClusterCallsImpl implements ClusterCalls {

    private final ClusterConnections connections;
    private final RightsService rights;

    /**
     * @param connections the sessions' clients
     * @param rights read again after a denial
     */
    public ClusterCallsImpl(ClusterConnections connections, RightsService rights) {
        this.connections = connections;
        this.rights = rights;
    }

    @Override
    public <T> T call(
            long userId, String sessionId, long clusterId, Function<RatchetClient, T> work) {
        try {
            return connections.call(userId, sessionId, clusterId, work);
        } catch (RefusedException e) {
            throw switch (e.reason()) {
                case TLS_REFUSED -> e.with("retryable", false);
                case CONNECTION_FAILED, TIMEOUT -> e.with("retryable", true);
                default -> e;
            };
        } catch (RatchetException e) {
            RefusedException refused = ClusterErrors.map(e, clusterId, userId);

            if (refused.reason() == RefusedException.Reason.DENIED) {
                throw refused.with(
                        "rightsChanged", rights.refreshAfterDenied(userId, sessionId, clusterId));
            }

            throw refused;
        } catch (IllegalArgumentException e) {
            throw ClusterErrors.invalid(e, clusterId, userId);
        }
    }
}
