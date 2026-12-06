package com.ratchetrelay.ui.rights;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.user.LockedException;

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
     * Caches rights just read another way (an upload's check).
     *
     * @param userId the user
     * @param sessionId the session
     * @param rights the rights
     */
    void remember(long userId, String sessionId, Rights rights);
}
