package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterCreated;
import com.ratchetrelay.ui.model.cluster.ClusterDefinition;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import java.util.List;
import java.util.function.Consumer;

/**
 * Cluster entries (u3.md section 2; mode {@code uploaded} only for now). Every active user lists
 * them all. A UI admin adds one with their own certificate for it, which must prove admin on {@code
 * *} there. A user proven admin on {@code *} on a cluster changes or removes it.
 */
public interface ClusterService {

    /**
     * @return every cluster, by name
     */
    List<Cluster> list();

    /**
     * @param id the cluster
     * @return it
     * @throws RefusedException NOT_FOUND
     */
    Cluster get(long id);

    /**
     * Adds a cluster: checks the definition and the certificate, connects with it, proves admin on
     * {@code *}, then saves both; the client goes to the session's pool.
     *
     * @param userId the adder
     * @param sessionId the adder's session, unlocked
     * @param mode the mode
     * @param definition the definition
     * @param upload the adder's certificate and key; wiped here
     * @return the cluster and the adder's certificate
     * @throws RefusedException INVALID, EXISTS, NOT_ADMIN, NO_UNLOCK_METHOD, the certificate
     *     checks' reasons and the connection failures
     * @throws LockedException when the session is locked
     */
    default ClusterCreated create(
            long userId,
            String sessionId,
            ClusterMode mode,
            ClusterDefinition definition,
            CertificateUpload upload) {
        return create(userId, sessionId, mode, definition, upload, saved -> {});
    }

    /**
     * Adds a cluster as {@link #create(long, String, ClusterMode, ClusterDefinition,
     * CertificateUpload)}, and runs more work in the transaction that saves it (wizard step 10
     * finishes setup there). When that work throws, nothing is saved.
     *
     * @param userId the adder
     * @param sessionId the adder's session, unlocked
     * @param mode the mode
     * @param definition the definition
     * @param upload the adder's certificate and key; wiped here
     * @param alsoInTransaction given the saved cluster, inside the transaction
     * @return the cluster and the adder's certificate
     * @throws RefusedException as the other form
     * @throws LockedException when the session is locked
     */
    ClusterCreated create(
            long userId,
            String sessionId,
            ClusterMode mode,
            ClusterDefinition definition,
            CertificateUpload upload,
            Consumer<Cluster> alsoInTransaction);

    /**
     * Changes a cluster, after connecting to the new definition with the caller's key. Its clients
     * close.
     *
     * @param userId the caller, proven admin on {@code *} there
     * @param sessionId the caller's session, unlocked
     * @param id the cluster
     * @param definition the new definition (the identity left out keeps the stored one)
     * @return the cluster as saved
     * @throws RefusedException NOT_FOUND, INVALID, EXISTS, NOT_ADMIN, NO_CERTIFICATE, and the
     *     connection failures
     * @throws LockedException when the session is locked
     */
    Cluster update(long userId, String sessionId, long id, ClusterDefinition definition);

    /**
     * Removes a cluster with every user's certificate for it. Its clients close.
     *
     * @param userId the caller, proven admin on {@code *} there
     * @param sessionId the caller's session (unlocked unless a proof less than the cache time old
     *     is cached)
     * @param id the cluster
     * @throws RefusedException NOT_FOUND, NOT_ADMIN, NO_CERTIFICATE
     * @throws LockedException when a proof must be read and the session is locked
     */
    void delete(long userId, String sessionId, long id);
}
