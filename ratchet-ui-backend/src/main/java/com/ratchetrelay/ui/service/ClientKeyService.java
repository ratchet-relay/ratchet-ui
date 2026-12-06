package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.ClientKey;

/**
 * Where a session's keys for a cluster come from: the user's stored certificate, opened with the
 * session's data key.
 */
public interface ClientKeyService {

    /**
     * Checks that a session can use a cluster: the user has a certificate there and the session is
     * unlocked.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @throws RefusedException NO_CERTIFICATE, NO_UNLOCK_METHOD
     * @throws LockedException when the session is locked
     */
    void check(long userId, String sessionId, long clusterId);

    /**
     * The user's key and chain for a cluster.
     *
     * @param userId the user
     * @param sessionId the session, unlocked
     * @param clusterId the cluster
     * @return the key and chain
     * @throws RefusedException NO_CERTIFICATE, NO_UNLOCK_METHOD
     * @throws LockedException when the session is locked
     */
    ClientKey key(long userId, String sessionId, long clusterId);
}
