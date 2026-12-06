package com.ratchetrelay.ui.config;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import java.util.function.Function;

/**
 * Calls to a cluster for the cluster API: the session's pooled client ({@code ClusterConnections}),
 * every SDK exception mapped to a problem ({@code ClusterErrors}, u4.md section 2), and after a
 * {@code DENIED} the user's rights read again at once, with {@code rightsChanged} in the problem
 * (section 3). The backend checks no rights itself: the server decides every call.
 */
public interface ClusterCalls {

    /**
     * Runs work with the session's client for a cluster.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param work the work; the SDK's exceptions it throws are mapped
     * @param <T> what it gives
     * @return what the work gave
     * @throws RefusedException every refusal, each with {@code retryable}; a {@code denied} one
     *     also with {@code rightsChanged}
     * @throws LockedException when the session is locked
     */
    <T> T call(long userId, String sessionId, long clusterId, Function<RatchetClient, T> work);
}
