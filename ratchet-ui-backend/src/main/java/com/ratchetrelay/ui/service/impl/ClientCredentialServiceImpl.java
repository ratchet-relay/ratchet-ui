package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.SessionCertificates;
import com.ratchetrelay.ui.config.UnlockedKeys;
import com.ratchetrelay.ui.crypto.FixedKeyManager;
import com.ratchetrelay.ui.crypto.KeyWrap;
import com.ratchetrelay.ui.crypto.PrivateKeySeal;
import com.ratchetrelay.ui.crypto.SessionKeyManager;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.ClientKey;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.model.issuer.IssuerState;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.ClientCredentialService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import com.ratchetrelay.ui.support.Pem;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import javax.net.ssl.X509KeyManager;

/**
 * The {@link ClientCredentialService}: B from the stored certificates, opened with the session's
 * data key; D from the enrollments and the {@link SessionCertificates}.
 */
public final class ClientCredentialServiceImpl implements ClientCredentialService {

    private final ClusterRepository clusters;
    private final UserCertRepository certificates;
    private final IssuerRepository issuers;
    private final UnlockMethodService unlockMethods;
    private final UnlockedKeys unlocked;
    private final PrivateKeySeal seal;
    private final SessionCertificates sessionCertificates;
    private final Clock clock;

    /**
     * @param clusters the cluster entries (the mode and state)
     * @param certificates the stored certificates and enrollments
     * @param issuers the clusters' issuers (an active one, its end)
     * @param unlockMethods the unlock (to tell locked from no method)
     * @param unlocked the sessions' data keys
     * @param seal how keys are stored
     * @param sessionCertificates the sessions' certificates (D)
     * @param clock the clock (an expired certificate or issuer is refused before connecting)
     */
    public ClientCredentialServiceImpl(
            ClusterRepository clusters,
            UserCertRepository certificates,
            IssuerRepository issuers,
            UnlockMethodService unlockMethods,
            UnlockedKeys unlocked,
            PrivateKeySeal seal,
            SessionCertificates sessionCertificates,
            Clock clock) {
        this.clusters = clusters;
        this.certificates = certificates;
        this.issuers = issuers;
        this.unlockMethods = unlockMethods;
        this.unlocked = unlocked;
        this.seal = seal;
        this.sessionCertificates = sessionCertificates;
        this.clock = clock;
    }

    @Override
    public void check(long userId, String sessionId, long clusterId) {
        Cluster cluster =
                clusters.find(clusterId)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NOT_FOUND,
                                        "no cluster " + clusterId));

        if (cluster.mode() == ClusterMode.ISSUED) {
            checkIssued(userId, sessionId, cluster);
            sessionCertificates.current(sessionId, userId, cluster);
        } else {
            stored(userId, clusterId);
            unlockMethods.requireUnlocked(userId, sessionId);
        }
    }

    @Override
    public X509KeyManager keyManager(long userId, String sessionId, Cluster cluster) {
        if (cluster.mode() == ClusterMode.ISSUED) {
            long clusterId = cluster.id();
            checkIssued(userId, sessionId, cluster);
            sessionCertificates.current(sessionId, userId, cluster);
            return new SessionKeyManager(() -> sessionCertificates.find(sessionId, clusterId));
        }

        return new FixedKeyManager(storedKey(userId, sessionId, cluster.id()));
    }

    /** The checks of a call on a cluster in mode issued, in the order of u5.md section 3.3. */
    private void checkIssued(long userId, String sessionId, Cluster cluster) {
        long clusterId = cluster.id();

        if (cluster.isPending()) {
            throw new RefusedException(
                    RefusedException.Reason.CLUSTER_PENDING,
                    "cluster "
                            + clusterId
                            + " is pending: no one uses it until the user who added it has"
                            + " enrolled");
        }

        UserCertificate enrolled =
                certificates
                        .find(userId, clusterId)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NO_CERTIFICATE,
                                        "you have not enrolled on cluster "
                                                + clusterId
                                                + ": enroll your certificate first",
                                        Map.of("enroll", true)));
        Instant now = clock.instant();

        if (!enrolled.info().notAfter().isAfter(now)) {
            throw new RefusedException(
                    RefusedException.Reason.CERTIFICATE_EXPIRED,
                    "your enrolled certificate for cluster "
                            + clusterId
                            + " expired at "
                            + enrolled.info().notAfter()
                            + ": enroll again with a new one",
                    Map.of("notAfter", enrolled.info().notAfter().toString(), "enroll", true));
        }

        unlockMethods.requireUnlocked(userId, sessionId);
        Issuer active =
                issuers.find(clusterId, IssuerState.ACTIVE)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NO_ISSUER,
                                        "cluster "
                                                + clusterId
                                                + " has no signed issuer: its key waits for the"
                                                + " operator's chain"));
        Instant end = active.notAfter().orElseThrow();

        if (!end.isAfter(now)) {
            throw IssuerServiceImpl.issuerExpired(clusterId, end);
        }
    }

    /** B: the user's stored key and chain, opened with the session's data key. */
    private ClientKey storedKey(long userId, String sessionId, long clusterId) {
        UserCertificate c = stored(userId, clusterId);
        unlockMethods.requireUnlocked(userId, sessionId);
        String sealed =
                c.privateKey()
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NO_CERTIFICATE,
                                        "no private key is stored for your certificate on cluster "
                                                + clusterId));
        byte[] dataKey =
                unlocked.dataKey(sessionId, userId)
                        .orElseThrow(() -> {
                            unlockMethods.requireUnlocked(userId, sessionId);
                            return new IllegalStateException("locked while opening a key");
                        });

        try {
            return new ClientKey(
                    seal.open(userId, clusterId, sealed, dataKey),
                    Pem.certificates(c.certificate(), "stored certificate"));
        } finally {
            KeyWrap.wipe(dataKey);
        }
    }

    /**
     * The stored certificate (B), refused with 409 {@code certificate-expired} once its not-after
     * has passed: the handshake would fail as {@code tls-refused}, which tells the user nothing.
     */
    private UserCertificate stored(long userId, long clusterId) {
        UserCertificate c =
                certificates
                        .find(userId, clusterId)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NO_CERTIFICATE,
                                        "you have no certificate for cluster " + clusterId));

        if (!c.info().notAfter().isAfter(clock.instant())) {
            throw new RefusedException(
                    RefusedException.Reason.CERTIFICATE_EXPIRED,
                    "your certificate for cluster "
                            + clusterId
                            + " expired at "
                            + c.info().notAfter()
                            + ": upload a new one (PUT /api/clusters/"
                            + clusterId
                            + "/certificate)",
                    Map.of("notAfter", c.info().notAfter().toString()));
        }

        return c;
    }
}
