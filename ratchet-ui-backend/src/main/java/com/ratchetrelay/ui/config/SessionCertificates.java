package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.SessionCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import java.time.Instant;
import java.util.Optional;

/**
 * The session certificates of signed-in sessions (mode {@code issued}, u5.md section 3.2), in
 * memory only (never in a session attribute, so never serialized), keyed by (session, cluster);
 * each entry names its user. A certificate is made on the first call that needs one and renewed at
 * two thirds of its life by the first call that starts after that, never inside a handshake.
 * Entries go when what they stand on ends ({@link SessionCertificatesListener}); the idle close of
 * a client keeps them.
 */
public interface SessionCertificates {

    /**
     * The session's certificate for a cluster: made when there is none (or it is another user's),
     * renewed when due. Made once for concurrent callers. The first of a (session, cluster) is
     * audited ({@code certificate.session-issued}); renewals are logged at INFO.
     *
     * @param sessionId the session
     * @param userId its user
     * @param cluster the cluster, in mode {@code issued}
     * @return the current certificate
     * @throws RefusedException NO_CERTIFICATE (no enrollment), CERTIFICATE_EXPIRED, NO_ISSUER,
     *     ISSUER_EXPIRED
     */
    SessionCertificate current(String sessionId, long userId, Cluster cluster);

    /**
     * The session's certificate for a cluster as it is: never made or renewed (the key manager
     * reads it at each handshake).
     *
     * @param sessionId the session
     * @param clusterId the cluster
     * @return the certificate, if any
     */
    Optional<SessionCertificate> find(String sessionId, long clusterId);

    /**
     * Makes a session certificate for a SPIFFE ID without keeping or auditing it: an enrollment's
     * check call, before the enrollment is stored (u5.md 9.2 answer 4). It lasts {@code
     * issuer.session-cert-minutes}, cut to the enrolled certificate's and the intermediate's ends,
     * and is due for renewal at two thirds of that.
     *
     * @param userId the user
     * @param clusterId the cluster, in mode {@code issued}
     * @param spiffeId the enrolled SPIFFE ID
     * @param enrolledNotAfter the end of the enrolled certificate
     * @return the certificate
     * @throws RefusedException NO_ISSUER, ISSUER_EXPIRED, CERTIFICATE_EXPIRED
     */
    SessionCertificate mint(long userId, long clusterId, String spiffeId, Instant enrolledNotAfter);

    /**
     * Keeps a certificate made elsewhere (an enrollment's check) as the session's current one,
     * replacing one there.
     *
     * @param sessionId the session
     * @param certificate the certificate
     */
    void put(String sessionId, SessionCertificate certificate);

    /**
     * Drops a session's certificates.
     *
     * @param sessionId the session
     */
    void drop(String sessionId);

    /**
     * Drops a user's certificates in every session but one.
     *
     * @param userId the user
     * @param keep a session to keep, or null
     */
    void dropUser(long userId, String keep);

    /**
     * Drops a user's certificates for a cluster, in every session.
     *
     * @param userId the user
     * @param clusterId the cluster
     */
    void dropUserCluster(long userId, long clusterId);

    /**
     * Drops every certificate of a cluster.
     *
     * @param clusterId the cluster
     */
    void dropCluster(long clusterId);

    /**
     * @return how many certificates are held (for tests and metrics)
     */
    int size();
}
