package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.exception.ErrorCode;
import com.ratchetrelay.client.exception.RatchetException;
import com.ratchetrelay.client.exception.ServerException;
import com.ratchetrelay.ui.config.ClientFactory;
import com.ratchetrelay.ui.config.ClientPool;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.UnlockedKeys;
import com.ratchetrelay.ui.crypto.FixedKeyManager;
import com.ratchetrelay.ui.crypto.KeyWrap;
import com.ratchetrelay.ui.crypto.PrivateKeySeal;
import com.ratchetrelay.ui.event.AdminProofChangedEvent;
import com.ratchetrelay.ui.event.CertificateChangedEvent;
import com.ratchetrelay.ui.exception.ConnectErrors;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.Rights;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.certificate.CertificateInfo;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.certificate.ClientKey;
import com.ratchetrelay.ui.model.certificate.StoredUpload;
import com.ratchetrelay.ui.model.certificate.UploadedCertificate;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.repository.AclRepository;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.CertificateUploadService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import com.ratchetrelay.ui.service.UserCertificateService;
import com.ratchetrelay.ui.support.CheckedConnection;
import com.ratchetrelay.ui.support.Pem;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;

/**
 * The {@link UserCertificateService}. Audit rows name the certificate (SPIFFE ID, fingerprint),
 * never the key.
 */
public final class UserCertificateServiceImpl implements UserCertificateService {

    private static final String UPLOAD = "certificate.upload";
    private static final String REPLACE = "certificate.replace";
    private static final String DELETE = "certificate.delete";
    private static final String ADMIN_CHANGED = "certificate.admin-changed";

    private final Database database;
    private final UserCertRepository certificates;
    private final ClusterRepository clusters;
    private final CertificateUploadService uploads;
    private final ClientFactory factory;
    private final ClientPool pool;
    private final UnlockMethodService unlockMethods;
    private final UnlockedKeys unlocked;
    private final PrivateKeySeal seal;
    private final AuditService audit;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final AclRepository acls;

    /**
     * @param database the database (transactions)
     * @param certificates the stored certificates
     * @param clusters the cluster entries
     * @param uploads the upload checks
     * @param factory builds clients
     * @param pool the sessions' clients
     * @param unlockMethods the unlock (locked or no method)
     * @param unlocked the sessions' data keys
     * @param seal how keys are stored
     * @param audit the audit log
     * @param clock the clock
     * @param events publishes {@link CertificateChangedEvent} and {@link AdminProofChangedEvent}
     * @param acls reads the ACL table through a client
     */
    public UserCertificateServiceImpl(
            Database database,
            UserCertRepository certificates,
            ClusterRepository clusters,
            CertificateUploadService uploads,
            ClientFactory factory,
            ClientPool pool,
            UnlockMethodService unlockMethods,
            UnlockedKeys unlocked,
            PrivateKeySeal seal,
            AuditService audit,
            Clock clock,
            ApplicationEventPublisher events,
            AclRepository acls) {
        this.database = database;
        this.certificates = certificates;
        this.clusters = clusters;
        this.uploads = uploads;
        this.factory = factory;
        this.pool = pool;
        this.unlockMethods = unlockMethods;
        this.unlocked = unlocked;
        this.seal = seal;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
        this.acls = acls;
    }

    @Override
    public Optional<UserCertificate> find(long userId, long clusterId) {
        return certificates.find(userId, clusterId);
    }

    @Override
    public List<UserCertificate> forUser(long userId) {
        return certificates.forUser(userId);
    }

    @Override
    public CheckedConnection connect(
            long userId, Cluster cluster, UploadedCertificate certificate) {
        RatchetClient client;

        try {
            client =
                    factory.connect(
                            cluster,
                            new FixedKeyManager(
                                    new ClientKey(certificate.privateKey(), certificate.chain())));
        } catch (RatchetException e) {
            throw ConnectErrors.map(e, cluster.id(), userId);
        }

        try {
            Rights rights;

            try {
                rights =
                        Rights.from(
                                cluster.id(),
                                certificate.spiffeId(),
                                acls.list(client),
                                clock.instant());
            } catch (ServerException e) {
                if (e.errorCode() != ErrorCode.DENIED) {
                    throw e;
                }

                rights = Rights.unknown(cluster.id(), certificate.spiffeId(), clock.instant());
            }

            return new CheckedConnection(client, rights);
        } catch (RatchetException e) {
            client.close();
            throw ConnectErrors.map(e, cluster.id(), userId);
        } catch (RuntimeException | Error e) {
            client.close();
            throw e;
        }
    }

    @Override
    public StoredUpload store(
            long userId,
            String sessionId,
            long clusterId,
            UploadedCertificate certificate,
            Rights rights) {
        unlockMethods.requireUnlocked(userId, sessionId);
        byte[] dataKey =
                unlocked.dataKey(sessionId, userId)
                        .orElseThrow(() -> {
                            unlockMethods.requireUnlocked(userId, sessionId);
                            return new IllegalStateException("locked while storing a key");
                        });

        try {
            Instant now = clock.instant();
            UserCertificate c =
                    UserCertificate.builder(userId, clusterId)
                            .info(certificate.info())
                            .certificate(Pem.encode(certificate.chain()))
                            .privateKey(
                                    seal.seal(userId, clusterId, certificate.privateKey(), dataKey))
                            .adminAll(rights.admin())
                            .rightsCheckedAt(rights.checkedAt())
                            .createdAt(now)
                            .updatedAt(now)
                            .build();
            return database.inTransaction(() -> {
                requireFree(userId, clusterId, certificate.spiffeId());
                boolean replaced = certificates.save(c);
                audit.record(
                        details(
                                        AuditEvent.builder(
                                                replaced ? REPLACE : UPLOAD, AuditOutcome.OK),
                                        userId,
                                        clusterId,
                                        certificate.info())
                                .detail("admin-all", Boolean.toString(rights.admin()))
                                .detail("rights-known", Boolean.toString(rights.rightsKnown()))
                                .build());
                return new StoredUpload(c, rights.forCluster(clusterId), replaced);
            });
        } finally {
            KeyWrap.wipe(dataKey);
        }
    }

    @Override
    public StoredUpload upload(
            long userId, String sessionId, long clusterId, CertificateUpload upload) {
        UploadedCertificate certificate;
        Cluster cluster;

        try {
            cluster =
                    clusters.find(clusterId)
                            .orElseThrow(() ->
                                    new RefusedException(
                                            RefusedException.Reason.NOT_FOUND,
                                            "no cluster " + clusterId));

            if (cluster.mode() != ClusterMode.UPLOADED) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID,
                        "cluster "
                                + clusterId
                                + " issues certificates: enroll yours (format enrollment)"
                                + " instead of uploading a certificate and key");
            }

            unlockMethods.requireUnlocked(userId, sessionId);

            try {
                certificate = uploads.check(upload);
            } catch (RefusedException e) {
                audit.record(
                        AuditEvent.builder(UPLOAD, AuditOutcome.FAILED)
                                .userId(userId)
                                .target(Long.toString(clusterId))
                                .clusterId(clusterId)
                                .detail("reason", e.reason().id())
                                .build());
                throw e;
            }
        } finally {
            upload.wipe();
        }

        try {
            requireFree(userId, clusterId, certificate.spiffeId());
        } catch (RefusedException e) {
            recordIdentityInUse(userId, clusterId, certificate.info());
            throw e;
        }

        CheckedConnection connection;

        try {
            connection = connect(userId, cluster, certificate);
        } catch (RefusedException e) {
            audit.record(
                    details(
                                    AuditEvent.builder(UPLOAD, AuditOutcome.FAILED),
                                    userId,
                                    clusterId,
                                    certificate.info())
                            .detail("reason", e.reason().id())
                            .build());
            throw e;
        }

        StoredUpload stored;

        try {
            stored = store(userId, sessionId, clusterId, certificate, connection.rights());
        } catch (RuntimeException | Error e) {
            connection.close();

            if (e instanceof RefusedException r
                    && r.reason() == RefusedException.Reason.IDENTITY_IN_USE) {
                recordIdentityInUse(userId, clusterId, certificate.info());
            }

            throw e;
        }

        events.publishEvent(new CertificateChangedEvent(userId, clusterId));
        pool.put(sessionId, userId, clusterId, connection.client());
        return stored;
    }

    @Override
    public void delete(long userId, long clusterId) {
        UserCertificate old =
                certificates
                        .find(userId, clusterId)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NOT_FOUND,
                                        "you have no certificate for cluster " + clusterId));
        database.inTransaction(() -> {
            if (!certificates.delete(userId, clusterId)) {
                throw new RefusedException(
                        RefusedException.Reason.NOT_FOUND,
                        "you have no certificate for cluster " + clusterId);
            }

            audit.record(
                    details(
                                    AuditEvent.builder(DELETE, AuditOutcome.OK),
                                    userId,
                                    clusterId,
                                    old.info())
                            .build());
            return null;
        });
        events.publishEvent(new CertificateChangedEvent(userId, clusterId));
    }

    @Override
    public void recordProof(long userId, Rights rights) {
        Optional<UserCertificate> old = certificates.find(userId, rights.clusterId());

        if (old.isEmpty() || !old.get().info().spiffeId().equals(rights.principal())) {
            return;
        }

        certificates.recordProof(userId, rights.clusterId(), rights.admin(), rights.checkedAt());

        if (old.get().adminAll() != rights.admin()) {
            events.publishEvent(
                    new AdminProofChangedEvent(userId, rights.clusterId(), rights.admin()));
            audit.record(
                    AuditEvent.builder(ADMIN_CHANGED, AuditOutcome.OK)
                            .userId(userId)
                            .target(Long.toString(rights.clusterId()))
                            .clusterId(rights.clusterId())
                            .principal(rights.principal())
                            .detail("admin-all", Boolean.toString(rights.admin()))
                            .detail("rights-known", Boolean.toString(rights.rightsKnown()))
                            .build());
        }
    }

    /**
     * Refuses a SPIFFE ID another UI user holds on the cluster (u5.md section 3.1 item 6); the
     * other user is not named in the answer.
     */
    private void requireFree(long userId, long clusterId, String spiffeId) {
        Optional<Long> holder = certificates.holder(clusterId, spiffeId);

        if (holder.isPresent() && holder.get() != userId) {
            throw new RefusedException(
                    RefusedException.Reason.IDENTITY_IN_USE,
                    "another UI user has this identity on cluster "
                            + clusterId
                            + ": ask for a certificate of your own");
        }
    }

    /** The audit row of an upload refused as {@code identity-in-use}: it names the other user. */
    private void recordIdentityInUse(long userId, long clusterId, CertificateInfo info) {
        Optional<Long> holder = certificates.holder(clusterId, info.spiffeId());
        audit.record(
                details(AuditEvent.builder(UPLOAD, AuditOutcome.FAILED), userId, clusterId, info)
                        .detail("reason", RefusedException.Reason.IDENTITY_IN_USE.id())
                        .detail("other-user", holder.map(Object::toString).orElse(null))
                        .build());
    }

    private static AuditEvent.Builder details(
            AuditEvent.Builder b, long userId, long clusterId, CertificateInfo info) {
        return b.userId(userId)
                .target(Long.toString(clusterId))
                .clusterId(clusterId)
                .principal(info.spiffeId())
                .detail("spiffe-id", info.spiffeId())
                .detail("fingerprint", info.fingerprintSha256())
                .detail("not-after", info.notAfter().toString());
    }
}
