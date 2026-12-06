package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.event.AdminProofChangedEvent;
import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.Rights;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.certificate.StoredUpload;
import com.ratchetrelay.ui.model.certificate.UploadedCertificate;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.support.CheckedConnection;
import java.util.List;
import java.util.Optional;

/**
 * Users' certificates for clusters (B, u3.md section 3): checked, proven against the cluster,
 * stored with the private key wrapped by the user's data key, replaced, deleted; and the proof of
 * admin on {@code *}.
 */
public interface UserCertificateService {

    /**
     * @param userId the user
     * @param clusterId the cluster
     * @return the user's certificate there
     */
    Optional<UserCertificate> find(long userId, long clusterId);

    /**
     * @param userId the user
     * @return the user's certificates
     */
    List<UserCertificate> forUser(long userId);

    /**
     * Connects to a cluster (saved or not) with an uploaded certificate and reads the rights
     * ({@code ACL_LIST}; {@code DENIED} gives rights unknown). The caller closes the connection or
     * hands its client to the pool.
     *
     * @param userId the user, for the log
     * @param cluster the cluster
     * @param certificate the certificate and key
     * @return the client and the rights
     * @throws RefusedException TLS_REFUSED, CONNECTION_FAILED, TIMEOUT
     */
    CheckedConnection connect(long userId, Cluster cluster, UploadedCertificate certificate);

    /**
     * Stores a checked certificate, replacing the user's one for the cluster (in the caller's
     * transaction, when there is one); audited. Publishes nothing: the caller does, after the
     * commit.
     *
     * @param userId the user
     * @param sessionId the session, unlocked
     * @param clusterId the cluster, saved
     * @param certificate the certificate and key
     * @param rights the rights read with it
     * @return what was stored
     * @throws RefusedException IDENTITY_IN_USE when another user holds the SPIFFE ID there
     * @throws LockedException when the session is locked
     */
    StoredUpload store(
            long userId,
            String sessionId,
            long clusterId,
            UploadedCertificate certificate,
            Rights rights);

    /**
     * Uploads a certificate for a saved cluster: checks, connects, proves, stores; the client goes
     * to the session's pool, and the user's earlier clients for the cluster close.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param upload the upload; wiped here
     * @return what was stored
     * @throws RefusedException the checks' reasons, NOT_FOUND, INVALID (a cluster not in uploaded
     *     mode), IDENTITY_IN_USE (another user holds the SPIFFE ID there), NO_UNLOCK_METHOD, and
     *     the connection failures
     * @throws LockedException when the session is locked
     */
    StoredUpload upload(long userId, String sessionId, long clusterId, CertificateUpload upload);

    /**
     * Deletes the user's certificate for a cluster; their clients for it close.
     *
     * @param userId the user
     * @param clusterId the cluster
     * @throws RefusedException NOT_FOUND when there is none
     */
    void delete(long userId, long clusterId);

    /**
     * Records the rights just read as the proof of admin on {@code *}; a proof that flips is
     * audited and publishes {@link AdminProofChangedEvent}.
     *
     * @param userId the user
     * @param rights the rights
     */
    void recordProof(long userId, Rights rights);
}
