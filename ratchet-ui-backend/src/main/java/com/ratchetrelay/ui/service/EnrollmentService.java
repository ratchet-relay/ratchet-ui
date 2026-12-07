package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.certificate.EnrollmentChallenge;
import com.ratchetrelay.ui.model.certificate.StoredUpload;
import com.ratchetrelay.ui.model.cluster.Cluster;
import java.util.function.Consumer;

/**
 * Enrollment on clusters in mode {@code issued} (u5.md section 3.1): the browser signs a challenge
 * with the user's own key, and only the certificate chain and the signature reach the backend. The
 * enrollment binds the UI user to the certificate's SPIFFE ID on the cluster until its not-after;
 * no key is stored. On a pending cluster the enrollment of its creator (any UI admin once the
 * creator is gone), proven admin on {@code *}, makes it active (section 4.1).
 */
public interface EnrollmentService {

    /**
     * A challenge for the session to sign. Needs an unlocked session.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @return the challenge
     * @throws RefusedException NOT_FOUND (also a pending cluster the user may not see), INVALID
     *     (mode {@code uploaded}), CLUSTER_PENDING (a pending cluster another user added),
     *     NO_UNLOCK_METHOD
     * @throws LockedException when the session is locked
     */
    EnrollmentChallenge challenge(long userId, String sessionId, long clusterId);

    /**
     * Enrolls, or replaces an enrollment: the challenge, the chain, the signature, the trust, the
     * principal, the dates, {@code identity-in-use}; then a session certificate for the ID is made
     * and the cluster is called once ({@code ACL_LIST} as the user). Stored on success; the session
     * certificate is kept as the session's, and the client goes to the pool. Audited ({@code
     * certificate.enroll}, {@code certificate.replace}, {@code cluster.activate}).
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param upload the enrollment ({@link CertificateUpload.Format#ENROLLMENT})
     * @return what was stored, and the rights read
     * @throws RefusedException as {@link #challenge}, and CHALLENGE_INVALID, CERTIFICATE_INVALID,
     *     SIGNATURE_INVALID, UNTRUSTED_CERTIFICATE, NO_SPIFFE_ID, OUTSIDE_TRUST_DOMAIN, EXPIRED,
     *     NOT_YET_VALID, IDENTITY_IN_USE, NO_ISSUER, ISSUER_EXPIRED, NOT_ADMIN (activation), and
     *     the connection failures (TLS_REFUSED when the cluster does not trust the issuer)
     * @throws LockedException when the session is locked
     */
    default StoredUpload enroll(
            long userId, String sessionId, long clusterId, CertificateUpload upload) {
        return enroll(userId, sessionId, clusterId, upload, activated -> {});
    }

    /**
     * Enrolls as {@link #enroll(long, String, long, CertificateUpload)}, and when the enrollment
     * activates a pending cluster, runs more work in the transaction that stores it (the wizard's
     * cluster step finishes setup there). When that work throws, nothing is stored and the cluster
     * stays pending.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param upload the enrollment ({@link CertificateUpload.Format#ENROLLMENT})
     * @param onActivated given the cluster as activated, inside the transaction; not run when the
     *     cluster was active already
     * @return what was stored, and the rights read
     * @throws RefusedException as the other form
     * @throws LockedException when the session is locked
     */
    StoredUpload enroll(
            long userId,
            String sessionId,
            long clusterId,
            CertificateUpload upload,
            Consumer<Cluster> onActivated);
}
