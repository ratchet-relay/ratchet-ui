package com.ratchetrelay.ui.config;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import java.util.function.Function;

/**
 * Calls to a cluster as a signed-in user: the session's pooled client, built from the user's
 * certificate and the key the session unlocked. Connection failures come back as {@link
 * RefusedException} ({@code tls-refused}, {@code connection-failed}, {@code timeout}); the server's
 * own refusals pass through as the SDK's exceptions.
 */
public interface ClusterConnections {

    /**
     * Runs work with the session's client for a cluster.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param work the work
     * @param <T> what it gives
     * @return what the work gave
     * @throws RefusedException NOT_FOUND, NO_CERTIFICATE, CERTIFICATE_EXPIRED, NO_UNLOCK_METHOD,
     *     CLUSTER_PENDING, NO_ISSUER, ISSUER_EXPIRED, TLS_REFUSED, CONNECTION_FAILED, TIMEOUT
     * @throws LockedException when the session is locked
     */
    <T> T call(long userId, String sessionId, long clusterId, Function<RatchetClient, T> work);
}
