package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.Rights;

/**
 * A user's rights on a cluster ({@code /api/clusters/{id}/me}): an {@code ACL_LIST} as the user,
 * worked out by {@link Rights}, cached per (session, cluster) for the setting {@code
 * rights.cache-seconds} (60). An answer from the cluster also updates the stored proof of admin on
 * {@code *}.
 */
public interface RightsService {

    /**
     * The rights of a session's user on a cluster.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param refresh true to skip the cache
     * @return the rights
     * @throws RefusedException NOT_FOUND, NO_CERTIFICATE, NO_UNLOCK_METHOD, and the connection
     *     failures
     * @throws LockedException when the session is locked and nothing is cached
     */
    Rights me(long userId, String sessionId, long clusterId, boolean refresh);

    /**
     * After the cluster said {@code DENIED} to a call: drops the cached rights for the session and
     * cluster and reads them again at once (one {@code ACL_LIST}, waited for a few seconds; a
     * refresh still running after that finishes in the background). A refresh that flips the proof
     * of admin on {@code *} records it, as {@link #me} does.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @return true when the rights now differ from those cached before, when none were cached, or
     *     when the refresh did not answer in time or failed (the browser then reads {@code /me}
     *     again)
     */
    boolean refreshAfterDenied(long userId, String sessionId, long clusterId);

    /**
     * Caches rights just read another way (an upload's check).
     *
     * @param userId the user
     * @param sessionId the session
     * @param rights the rights
     */
    void remember(long userId, String sessionId, Rights rights);

    /**
     * Drops the cached rights for a session and cluster, so the next {@link #me} reads them again
     * (after an ACL change the user's own rights may differ).
     *
     * @param sessionId the session
     * @param clusterId the cluster
     */
    void forget(String sessionId, long clusterId);
}
