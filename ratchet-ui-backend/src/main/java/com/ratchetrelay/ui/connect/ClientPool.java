package com.ratchetrelay.ui.connect;

import com.ratchetrelay.client.RatchetClient;
import java.time.Duration;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The clients of signed-in sessions, keyed by (session, cluster): a session's key is unlocked per
 * session, so its clients end with the unlock. A client is built on first use, once per key
 * (concurrent callers wait on the same build, outside any lock on the pool), and closed when idle,
 * when its session ends or locks, and when the user's certificate or the cluster changes.
 */
public interface ClientPool {

    /**
     * Runs work with the session's client for a cluster, building it first when there is none.
     *
     * @param sessionId the session
     * @param userId its user
     * @param clusterId the cluster
     * @param build builds (connects) a client; called by one caller only
     * @param work the work
     * @param <T> what it gives
     * @return what the work gave
     */
    <T> T use(
            String sessionId,
            long userId,
            long clusterId,
            Supplier<RatchetClient> build,
            Function<RatchetClient, T> work);

    /**
     * Puts a client already connected (an upload's check) in the pool, closing one it replaces.
     *
     * @param sessionId the session
     * @param userId its user
     * @param clusterId the cluster
     * @param client the client
     */
    void put(String sessionId, long userId, long clusterId, RatchetClient client);

    /**
     * Closes a session's clients.
     *
     * @param sessionId the session
     * @return how many were closed
     */
    int closeSession(String sessionId);

    /**
     * Closes a user's clients in every session but one.
     *
     * @param userId the user
     * @param keep a session to keep, or null
     * @return how many were closed
     */
    int closeUser(long userId, String keep);

    /**
     * Closes a user's clients for a cluster, in every session.
     *
     * @param userId the user
     * @param clusterId the cluster
     * @return how many were closed
     */
    int closeUserCluster(long userId, long clusterId);

    /**
     * Closes every client of a cluster.
     *
     * @param clusterId the cluster
     * @return how many were closed
     */
    int closeCluster(long clusterId);

    /**
     * Closes the clients not used for a while (and not in use).
     *
     * @param idle how long unused
     * @return how many were closed
     */
    int closeIdle(Duration idle);

    /** Closes every client (at shutdown). */
    void closeAll();

    /**
     * @return how many clients the pool holds (for tests and metrics)
     */
    int size();
}
