package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.crypto.FixedKeyManager;
import com.ratchetrelay.ui.crypto.SessionKeyManager;
import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.cluster.Cluster;
import javax.net.ssl.X509KeyManager;

/**
 * What a session presents to a cluster: in mode {@code uploaded} (B) the user's stored key, opened
 * with the session's data key; in mode {@code issued} (D) the session's certificate for the user's
 * enrolled SPIFFE ID, made and renewed in memory. Both need an unlocked session (u5.md answer A).
 */
public interface ClientCredentialService {

    /**
     * Checks that a session can use a cluster, at the start of every call. B: the user has a
     * certificate there, not expired, and the session is unlocked. D, in order: the cluster is
     * active, the user has enrolled there (409 {@code no-certificate} with {@code enroll: true}),
     * the enrolled certificate has not expired, the session is unlocked, the cluster has an active
     * issuer that has not ended; then the session certificate is made or, when due, renewed (here,
     * never inside a handshake).
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @throws RefusedException NOT_FOUND, NO_CERTIFICATE, CERTIFICATE_EXPIRED, NO_UNLOCK_METHOD,
     *     CLUSTER_PENDING, NO_ISSUER, ISSUER_EXPIRED
     * @throws LockedException when the session is locked
     */
    void check(long userId, String sessionId, long clusterId);

    /**
     * The key manager a client for the session is built over: a {@link FixedKeyManager} over the
     * user's opened key (B), or a {@link SessionKeyManager} over the session's certificates (D; one
     * is made when there is none).
     *
     * @param userId the user
     * @param sessionId the session, unlocked
     * @param cluster the cluster (its id and mode; it may be a changed, unsaved entry)
     * @return the key manager
     * @throws RefusedException as {@link #check}
     * @throws LockedException when the session is locked
     */
    X509KeyManager keyManager(long userId, String sessionId, Cluster cluster);
}
