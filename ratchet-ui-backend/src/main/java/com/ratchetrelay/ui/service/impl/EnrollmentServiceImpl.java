package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.exception.ErrorCode;
import com.ratchetrelay.client.exception.RatchetException;
import com.ratchetrelay.client.exception.ServerException;
import com.ratchetrelay.ui.config.ClientFactory;
import com.ratchetrelay.ui.config.ClientPool;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.EnrollmentChallenges;
import com.ratchetrelay.ui.config.SessionCertificates;
import com.ratchetrelay.ui.config.impl.SessionCertificatesImpl;
import com.ratchetrelay.ui.crypto.ChallengeSignatures;
import com.ratchetrelay.ui.crypto.SessionKeyManager;
import com.ratchetrelay.ui.event.CertificateChangedEvent;
import com.ratchetrelay.ui.exception.ConnectErrors;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.Rights;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.certificate.CertificateInfo;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.certificate.EnrollmentChallenge;
import com.ratchetrelay.ui.model.certificate.SessionCertificate;
import com.ratchetrelay.ui.model.certificate.StoredUpload;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.model.issuer.IssuerState;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.repository.AclRepository;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.EnrollmentService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.UiAdminService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import com.ratchetrelay.ui.support.EnrollmentChecks;
import com.ratchetrelay.ui.support.IssuerChains;
import com.ratchetrelay.ui.support.Pem;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.springframework.context.ApplicationEventPublisher;

/**
 * The {@link EnrollmentService}. Audit rows name the certificate (SPIFFE ID, fingerprint), never
 * the signature, the challenge's bytes or a key.
 */
public final class EnrollmentServiceImpl implements EnrollmentService {

    private static final String ENROLL = "certificate.enroll";
    private static final String REPLACE = "certificate.replace";
    private static final String ACTIVATE = "cluster.activate";
    private static final String NOT_TRUSTED =
            "the cluster does not trust this issuer: was the chain signed by its client CA?";

    private final Database database;
    private final ClusterRepository clusters;
    private final UserCertRepository certificates;
    private final IssuerRepository issuers;
    private final EnrollmentChallenges challenges;
    private final SessionCertificates sessionCertificates;
    private final ClientFactory factory;
    private final ClientPool pool;
    private final AclRepository acls;
    private final UnlockMethodService unlockMethods;
    private final UiAdminService admins;
    private final SetupService setup;
    private final AuditService audit;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    /**
     * @param database the database (transactions)
     * @param clusters the cluster entries
     * @param certificates the users' certificates and enrollments
     * @param issuers the clusters' issuers (the anchor and the intermediate)
     * @param challenges the open challenges
     * @param sessionCertificates the sessions' certificates
     * @param factory builds clients
     * @param pool the sessions' clients
     * @param acls reads the ACL table through a client
     * @param unlockMethods the unlock (locked or no method)
     * @param admins who is a UI admin (an orphaned pending cluster)
     * @param setup the public URL (the challenge's origin)
     * @param audit the audit log
     * @param clock the clock
     * @param events publishes {@link CertificateChangedEvent}
     */
    public EnrollmentServiceImpl(
            Database database,
            ClusterRepository clusters,
            UserCertRepository certificates,
            IssuerRepository issuers,
            EnrollmentChallenges challenges,
            SessionCertificates sessionCertificates,
            ClientFactory factory,
            ClientPool pool,
            AclRepository acls,
            UnlockMethodService unlockMethods,
            UiAdminService admins,
            SetupService setup,
            AuditService audit,
            Clock clock,
            ApplicationEventPublisher events) {
        this.database = database;
        this.clusters = clusters;
        this.certificates = certificates;
        this.issuers = issuers;
        this.challenges = challenges;
        this.sessionCertificates = sessionCertificates;
        this.factory = factory;
        this.pool = pool;
        this.acls = acls;
        this.unlockMethods = unlockMethods;
        this.admins = admins;
        this.setup = setup;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
    }

    @Override
    public EnrollmentChallenge challenge(long userId, String sessionId, long clusterId) {
        cluster(userId, clusterId);
        unlockMethods.requireUnlocked(userId, sessionId);
        String origin =
                setup.publicUrl()
                        .map(PublicUrl::value)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.STATE, "no public URL is set"));
        return challenges.issue(sessionId, userId, clusterId, origin);
    }

    @Override
    public StoredUpload enroll(
            long userId,
            String sessionId,
            long clusterId,
            CertificateUpload upload,
            Consumer<Cluster> onActivated) {
        if (upload.format() != CertificateUpload.Format.ENROLLMENT) {
            throw new IllegalArgumentException("not an enrollment: " + upload.format());
        }

        Cluster cluster = cluster(userId, clusterId);
        unlockMethods.requireUnlocked(userId, sessionId);
        boolean replacing = certificates.find(userId, clusterId).isPresent();
        String action = replacing ? REPLACE : ENROLL;
        List<X509Certificate> chain;
        CertificateInfo info;

        try {
            chain = check(userId, sessionId, cluster, upload);
            X509Certificate leaf = chain.get(0);
            String spiffeId = principal(cluster, leaf);
            EnrollmentChecks.dates(leaf, clock.instant());
            info = EnrollmentChecks.info(chain, spiffeId);
        } catch (RefusedException e) {
            audit.record(
                    AuditEvent.builder(action, AuditOutcome.FAILED)
                            .userId(userId)
                            .target(Long.toString(clusterId))
                            .clusterId(clusterId)
                            .detail("reason", e.reason().id())
                            .build());
            throw e;
        }

        if (holdsOther(userId, clusterId, info.spiffeId())) {
            recordIdentityInUse(action, userId, clusterId, info);
            throw identityInUse(clusterId);
        }

        // The check call: a session certificate for the ID, made before anything is stored. The
        // key manager hands it out until it is kept as the session's; then it reads the session's
        // current one, so the pooled client follows renewals.
        SessionCertificate made;

        try {
            made = sessionCertificates.mint(userId, clusterId, info.spiffeId(), info.notAfter());
        } catch (RefusedException e) {
            audit.record(failed(action, userId, clusterId, info, e).build());
            throw e;
        }

        AtomicBoolean kept = new AtomicBoolean();
        SessionKeyManager keys =
                new SessionKeyManager(() ->
                        kept.get()
                                ? sessionCertificates.find(sessionId, clusterId)
                                : Optional.of(made));
        RatchetClient client;
        Rights rights;

        try {
            client = connect(userId, cluster, keys);

            try {
                rights = rights(client, clusterId, info.spiffeId());
            } catch (RatchetException e) {
                client.close();
                throw mapped(e, clusterId, userId);
            }
        } catch (RefusedException e) {
            audit.record(failed(action, userId, clusterId, info, e).build());
            throw e;
        }

        boolean activating = cluster.isPending();

        if (activating && !rights.admin()) {
            client.close();
            audit.record(
                    describe(
                                    AuditEvent.builder(ACTIVATE, AuditOutcome.DENIED),
                                    userId,
                                    clusterId,
                                    info)
                            .detail("reason", RefusedException.Reason.NOT_ADMIN.id())
                            .detail("rights-known", Boolean.toString(rights.rightsKnown()))
                            .build());
            throw ClusterServiceImpl.notAdmin(rights);
        }

        Instant now = clock.instant();
        UserCertificate row =
                UserCertificate.builder(userId, clusterId)
                        .info(info)
                        .certificate(Pem.encode(chain))
                        .adminAll(rights.admin())
                        .rightsCheckedAt(rights.checkedAt())
                        .createdAt(now)
                        .updatedAt(now)
                        .build();
        boolean replaced;

        try {
            replaced =
                    database.inTransaction(() -> {
                        if (holdsOther(userId, clusterId, info.spiffeId())) {
                            throw identityInUse(clusterId);
                        }

                        boolean r = certificates.save(row);

                        if (activating && !clusters.activate(clusterId, now)) {
                            throw new RefusedException(
                                    RefusedException.Reason.STATE,
                                    "cluster " + clusterId + " is no longer pending");
                        }

                        audit.record(
                                describe(
                                                AuditEvent.builder(
                                                        r ? REPLACE : ENROLL, AuditOutcome.OK),
                                                userId,
                                                clusterId,
                                                info)
                                        .detail("admin-all", Boolean.toString(rights.admin()))
                                        .detail(
                                                "rights-known",
                                                Boolean.toString(rights.rightsKnown()))
                                        .build());

                        if (activating) {
                            audit.record(
                                    describe(
                                                    AuditEvent.builder(ACTIVATE, AuditOutcome.OK),
                                                    userId,
                                                    clusterId,
                                                    info)
                                            .detail(
                                                    "rights-known",
                                                    Boolean.toString(rights.rightsKnown()))
                                            .build());
                            onActivated.accept(
                                    clusters.find(clusterId)
                                            .orElseThrow(() ->
                                                    new IllegalStateException(
                                                            "cluster "
                                                                    + clusterId
                                                                    + " went while activating")));
                        }

                        return r;
                    });
        } catch (RuntimeException | Error e) {
            client.close();

            if (e instanceof RefusedException r
                    && r.reason() == RefusedException.Reason.IDENTITY_IN_USE) {
                recordIdentityInUse(action, userId, clusterId, info);
            }

            throw e;
        }

        // The user's other clients and session certificates for the cluster go; this session
        // keeps the check's certificate and client.
        events.publishEvent(new CertificateChangedEvent(userId, clusterId));
        sessionCertificates.put(sessionId, made);
        kept.set(true);
        audit.record(SessionCertificatesImpl.issued(made));
        pool.put(sessionId, userId, clusterId, client);
        return new StoredUpload(row, rights.forCluster(clusterId), replaced);
    }

    /**
     * The cluster, in mode issued, as this user may enroll on it: a pending one only by its
     * creator, or by any UI admin once the creator is gone; hidden from other users who are not UI
     * admins.
     */
    private Cluster cluster(long userId, long clusterId) {
        Optional<Cluster> found = clusters.find(clusterId);

        if (found.isPresent() && found.get().isPending()) {
            Cluster c = found.get();
            boolean creator = c.createdBy().map(id -> id == userId).orElse(false);

            if (!creator) {
                boolean admin = admins.isAdmin(userId);

                if (!admin) {
                    found = Optional.empty();
                } else if (c.createdBy().isPresent()) {
                    throw new RefusedException(
                            RefusedException.Reason.CLUSTER_PENDING,
                            "cluster "
                                    + clusterId
                                    + " is pending: only the user who added it enrolls on it"
                                    + " until it is active");
                }
            }
        }

        Cluster cluster =
                found.orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.NOT_FOUND, "no cluster " + clusterId));

        if (cluster.mode() != ClusterMode.ISSUED) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID,
                    "cluster "
                            + clusterId
                            + " takes uploaded certificates: upload a certificate and key (format"
                            + " pem or pkcs12) instead of enrolling");
        }

        return cluster;
    }

    /**
     * The checks up to the principal: size, the challenge (used up here whatever follows), the
     * chain, the signature, the trust.
     *
     * @return the chain
     */
    private List<X509Certificate> check(
            long userId, String sessionId, Cluster cluster, CertificateUpload upload) {
        if (upload.size() > CertificateUploadServiceImpl.MAX_SIZE) {
            throw new RefusedException(
                    RefusedException.Reason.CERTIFICATE_INVALID,
                    "the enrollment is larger than 64 KiB");
        }

        EnrollmentChallenge challenge =
                challenges
                        .take(sessionId, upload.challengeId().orElse(""))
                        .filter(c -> c.userId() == userId && c.clusterId() == cluster.id())
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.CHALLENGE_INVALID,
                                        "the challenge is unknown, used or expired: ask for a"
                                                + " new one"));
        List<X509Certificate> chain = EnrollmentChecks.parse(upload.certificate().orElse(""));
        byte[] signature;

        try {
            signature = Base64.getUrlDecoder().decode(upload.signature().orElse(""));
        } catch (IllegalArgumentException e) {
            throw badSignature("signature: base64url is needed");
        }

        if (!ChallengeSignatures.verify(
                chain.get(0).getPublicKey(), challenge.bytes(), signature)) {
            throw badSignature(
                    "the signature over the challenge does not check with the certificate's key"
                            + " (ECDSA as r||s, Ed25519, or RSA PKCS#1 v1.5 with SHA-256)");
        }

        Issuer active = activeIssuer(cluster.id());
        X509Certificate intermediate =
                Pem.certificates(active.certificate().orElseThrow(), "stored intermediate").get(0);
        List<X509Certificate> above =
                Pem.certificates(active.chain().orElseThrow(), "stored chain");
        EnrollmentChecks.trust(chain, intermediate, above, clock.instant());
        return chain;
    }

    private String principal(Cluster cluster, X509Certificate leaf) {
        Issuer active = activeIssuer(cluster.id());
        return EnrollmentChecks.principal(
                leaf, IssuerChains.trustDomain(cluster), active.nameConstraint().orElse(null));
    }

    /** The active issuer, in date. */
    private Issuer activeIssuer(long clusterId) {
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

        if (!end.isAfter(clock.instant())) {
            throw IssuerServiceImpl.issuerExpired(clusterId, end);
        }

        return active;
    }

    private RatchetClient connect(long userId, Cluster cluster, SessionKeyManager keys) {
        try {
            return factory.connect(cluster, keys);
        } catch (RatchetException e) {
            throw mapped(e, cluster.id(), userId);
        }
    }

    private Rights rights(RatchetClient client, long clusterId, String spiffeId) {
        try {
            return Rights.from(clusterId, spiffeId, acls.list(client), clock.instant());
        } catch (ServerException e) {
            if (e.errorCode() != ErrorCode.DENIED) {
                throw e;
            }

            return Rights.unknown(clusterId, spiffeId, clock.instant());
        }
    }

    /** The connection failures; a TLS refusal says what it most likely means here. */
    private static RuntimeException mapped(RatchetException e, long clusterId, long userId) {
        RuntimeException m = ConnectErrors.map(e, clusterId, userId);

        if (m instanceof RefusedException r && r.reason() == RefusedException.Reason.TLS_REFUSED) {
            RefusedException d =
                    new RefusedException(
                            RefusedException.Reason.TLS_REFUSED, NOT_TRUSTED, r.properties());
            d.setStackTrace(r.getStackTrace());
            return d;
        }

        return m;
    }

    private boolean holdsOther(long userId, long clusterId, String spiffeId) {
        Optional<Long> holder = certificates.holder(clusterId, spiffeId);
        return holder.isPresent() && holder.get() != userId;
    }

    private static RefusedException identityInUse(long clusterId) {
        return new RefusedException(
                RefusedException.Reason.IDENTITY_IN_USE,
                "another UI user has this identity on cluster "
                        + clusterId
                        + ": ask for a certificate of your own");
    }

    /** The audit row of an enrollment refused as {@code identity-in-use}: it names the other. */
    private void recordIdentityInUse(
            String action, long userId, long clusterId, CertificateInfo info) {
        Optional<Long> holder = certificates.holder(clusterId, info.spiffeId());
        audit.record(
                describe(AuditEvent.builder(action, AuditOutcome.FAILED), userId, clusterId, info)
                        .detail("reason", RefusedException.Reason.IDENTITY_IN_USE.id())
                        .detail("other-user", holder.map(Object::toString).orElse(null))
                        .build());
    }

    private static AuditEvent.Builder failed(
            String action, long userId, long clusterId, CertificateInfo info, RefusedException e) {
        return describe(AuditEvent.builder(action, AuditOutcome.FAILED), userId, clusterId, info)
                .detail("reason", e.reason().id());
    }

    private static AuditEvent.Builder describe(
            AuditEvent.Builder b, long userId, long clusterId, CertificateInfo info) {
        return b.userId(userId)
                .target(Long.toString(clusterId))
                .clusterId(clusterId)
                .principal(info.spiffeId())
                .detail("spiffe-id", info.spiffeId())
                .detail("fingerprint", info.fingerprintSha256())
                .detail("not-after", info.notAfter().toString());
    }

    private static RefusedException badSignature(String message) {
        return new RefusedException(RefusedException.Reason.SIGNATURE_INVALID, message);
    }
}
