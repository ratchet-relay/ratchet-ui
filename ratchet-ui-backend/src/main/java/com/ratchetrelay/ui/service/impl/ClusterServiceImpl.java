package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.exception.RatchetException;
import com.ratchetrelay.ui.config.ClientFactory;
import com.ratchetrelay.ui.config.ClientPool;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.event.CertificateChangedEvent;
import com.ratchetrelay.ui.event.ClusterChangedEvent;
import com.ratchetrelay.ui.exception.ConnectErrors;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.Rights;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.certificate.StoredUpload;
import com.ratchetrelay.ui.model.certificate.UploadedCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterCreated;
import com.ratchetrelay.ui.model.cluster.ClusterDefinition;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.cluster.ClusterState;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.CertificateUploadService;
import com.ratchetrelay.ui.service.ClientCredentialService;
import com.ratchetrelay.ui.service.ClusterService;
import com.ratchetrelay.ui.service.IssuerService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import com.ratchetrelay.ui.service.UserCertificateService;
import com.ratchetrelay.ui.support.CheckedConnection;
import com.ratchetrelay.ui.support.ClusterChecks;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.context.ApplicationEventPublisher;

/**
 * The {@link ClusterService}. Audited: create, update, delete, each ok, denied or failed. A cluster
 * in mode {@code issued} is made pending with its issuer key ({@link IssuerService}).
 */
public final class ClusterServiceImpl implements ClusterService {

    private static final String CREATE = "cluster.create";
    private static final String UPDATE = "cluster.update";
    private static final String DELETE = "cluster.delete";
    private static final String RULE_HINT =
            ": only an ACL rule with admin on * counts, never the server's "
                    + "bootstrap admin_principal; run rr_acl create-principal --grant='*:all' for this ID first";
    private static final String BOOTSTRAP =
            " (the cluster lets it act only through its bootstrap admin_principal)";

    private final Database database;
    private final ClusterRepository clusters;
    private final UserCertRepository certificateRows;
    private final UserCertificateService certificates;
    private final CertificateUploadService uploads;
    private final ClientCredentialService credentials;
    private final ClientFactory factory;
    private final ClientPool pool;
    private final RightsService rights;
    private final UnlockMethodService unlockMethods;
    private final IssuerService issuers;
    private final AuditService audit;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    /**
     * @param database the database (transactions)
     * @param clusters the cluster entries
     * @param certificateRows the stored certificates (counts)
     * @param certificates the users' certificates
     * @param uploads the upload checks
     * @param credentials what the caller presents (a change is tried with it)
     * @param factory builds clients
     * @param pool the sessions' clients
     * @param rights the users' rights (the proof of admin on {@code *})
     * @param unlockMethods the unlock
     * @param issuers the issuers (a cluster in mode {@code issued} gets its key)
     * @param audit the audit log
     * @param clock the clock
     * @param events publishes {@link ClusterChangedEvent} and {@link CertificateChangedEvent}
     */
    public ClusterServiceImpl(
            Database database,
            ClusterRepository clusters,
            UserCertRepository certificateRows,
            UserCertificateService certificates,
            CertificateUploadService uploads,
            ClientCredentialService credentials,
            ClientFactory factory,
            ClientPool pool,
            RightsService rights,
            UnlockMethodService unlockMethods,
            IssuerService issuers,
            AuditService audit,
            Clock clock,
            ApplicationEventPublisher events) {
        this.database = database;
        this.clusters = clusters;
        this.certificateRows = certificateRows;
        this.certificates = certificates;
        this.uploads = uploads;
        this.credentials = credentials;
        this.factory = factory;
        this.pool = pool;
        this.rights = rights;
        this.unlockMethods = unlockMethods;
        this.issuers = issuers;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
    }

    @Override
    public List<Cluster> list(long userId, boolean admin) {
        List<Cluster> out = new ArrayList<>();

        for (Cluster c : clusters.list()) {
            if (sees(userId, admin, c)) {
                out.add(c);
            }
        }

        return out;
    }

    @Override
    public Cluster get(long userId, boolean admin, long id) {
        return clusters.find(id)
                .filter(c -> sees(userId, admin, c))
                .orElseThrow(() -> notFound(id));
    }

    @Override
    public Cluster createIssued(long userId, String sessionId, ClusterDefinition definition) {
        ClusterDefinition d = ClusterChecks.check(definition);
        // The trust domain goes in the CSR's command (--domain), so the intermediate is
        // constrained to it.
        String identity =
                ClusterChecks.identity(d)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.INVALID,
                                        "mode issued: give trustDomain (or serverIdentity),"
                                                + " so the intermediate is signed for that"
                                                + " trust domain only"));

        if (clusters.nameTaken(d.name(), null)) {
            throw new RefusedException(
                    RefusedException.Reason.EXISTS, "a cluster named " + d.name() + " exists");
        }

        unlockMethods.requireUnlocked(userId, sessionId);
        Instant now = clock.instant();
        Cluster draft =
                Cluster.builder()
                        .name(d.name())
                        .mode(ClusterMode.ISSUED)
                        .state(ClusterState.PENDING)
                        .nodes(d.nodes())
                        .serverCa(d.serverCa())
                        .serverIdentity(identity)
                        .addressMap(d.addressMap())
                        .createdBy(userId)
                        .createdAt(now)
                        .updatedAt(now)
                        .build();
        return database.inTransaction(() -> {
            Cluster saved = clusters.insert(draft);
            audit.record(
                    describe(AuditEvent.builder(CREATE, AuditOutcome.OK), userId, saved).build());
            issuers.makeKey(userId, saved, false);
            return saved;
        });
    }

    @Override
    public ClusterCreated create(
            long userId,
            String sessionId,
            ClusterMode mode,
            ClusterDefinition definition,
            CertificateUpload upload,
            Consumer<Cluster> alsoInTransaction) {
        UploadedCertificate certificate;
        ClusterDefinition d;

        try {
            if (mode != ClusterMode.UPLOADED) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID,
                        "mode issued: add the cluster without a certificate; you enroll once its"
                                + " issuer is signed");
            }

            d = ClusterChecks.check(definition);

            if (clusters.nameTaken(d.name(), null)) {
                throw new RefusedException(
                        RefusedException.Reason.EXISTS, "a cluster named " + d.name() + " exists");
            }

            unlockMethods.requireUnlocked(userId, sessionId);
            certificate = uploads.check(upload);
        } finally {
            upload.wipe();
        }

        Instant now = clock.instant();
        Cluster draft =
                Cluster.builder()
                        .name(d.name())
                        .mode(mode)
                        .nodes(d.nodes())
                        .serverCa(d.serverCa())
                        .serverIdentity(
                                ClusterChecks.identity(d)
                                        .orElse(ClusterChecks.identityFor(certificate.spiffeId())))
                        .addressMap(d.addressMap())
                        .createdBy(userId)
                        .createdAt(now)
                        .updatedAt(now)
                        .build();
        CheckedConnection connection;

        try {
            connection = certificates.connect(userId, draft, certificate);
        } catch (RefusedException e) {
            audit.record(
                    describe(AuditEvent.builder(CREATE, AuditOutcome.FAILED), userId, draft)
                            .principal(certificate.spiffeId())
                            .detail("reason", e.reason().id())
                            .build());
            throw e;
        }

        Rights proof = connection.rights();

        if (!proof.admin()) {
            connection.close();
            audit.record(
                    describe(AuditEvent.builder(CREATE, AuditOutcome.DENIED), userId, draft)
                            .principal(certificate.spiffeId())
                            .detail("reason", RefusedException.Reason.NOT_ADMIN.id())
                            .detail("rights-known", Boolean.toString(proof.rightsKnown()))
                            .build());
            throw notAdmin(proof);
        }

        ClusterCreated created;

        try {
            created =
                    database.inTransaction(() -> {
                        Cluster saved = clusters.insert(draft);
                        StoredUpload stored =
                                certificates.store(
                                        userId, sessionId, saved.id(), certificate, proof);
                        audit.record(
                                describe(AuditEvent.builder(CREATE, AuditOutcome.OK), userId, saved)
                                        .principal(certificate.spiffeId())
                                        .build());
                        alsoInTransaction.accept(saved);
                        return new ClusterCreated(saved, stored);
                    });
        } catch (RuntimeException | Error e) {
            connection.close();
            throw e;
        }

        // Before the client goes to the pool: the listeners would close it.
        events.publishEvent(new CertificateChangedEvent(userId, created.cluster().id()));
        pool.put(sessionId, userId, created.cluster().id(), connection.client());
        rights.remember(userId, sessionId, created.certificate().rights());
        return created;
    }

    @Override
    public Cluster update(
            long userId, String sessionId, boolean admin, long id, ClusterDefinition definition) {
        Cluster current = get(userId, admin, id);

        if (current.isPending()) {
            return updatePending(userId, sessionId, admin, current, definition);
        }

        Rights proof = requireAdmin(userId, sessionId, current, UPDATE);
        ClusterDefinition d = ClusterChecks.check(definition);

        if (clusters.nameTaken(d.name(), id)) {
            throw new RefusedException(
                    RefusedException.Reason.EXISTS, "a cluster named " + d.name() + " exists");
        }

        Cluster changed = changed(current, d);

        try {
            RatchetClient trial =
                    factory.connect(changed, credentials.keyManager(userId, sessionId, changed));
            trial.close();
        } catch (RatchetException e) {
            RuntimeException mapped = ConnectErrors.map(e, id, userId);

            if (mapped instanceof RefusedException r) {
                audit.record(
                        describe(AuditEvent.builder(UPDATE, AuditOutcome.FAILED), userId, changed)
                                .principal(proof.principal())
                                .detail("reason", r.reason().id())
                                .build());
            }

            throw mapped;
        }

        database.inTransaction(() -> {
            if (!clusters.update(changed)) {
                throw notFound(id);
            }

            audit.record(
                    describe(AuditEvent.builder(UPDATE, AuditOutcome.OK), userId, changed)
                            .principal(proof.principal())
                            .build());
            return null;
        });
        events.publishEvent(new ClusterChangedEvent(id, false));
        return get(userId, admin, id);
    }

    @Override
    public void delete(long userId, String sessionId, boolean admin, long id) {
        Cluster current = get(userId, admin, id);
        String principal;

        if (current.isPending()) {
            requireCreator(userId, admin, current);
            principal = null;
        } else {
            principal = requireAdmin(userId, sessionId, current, DELETE).principal();
        }

        database.inTransaction(() -> {
            int count = certificateRows.countForCluster(id);

            if (!clusters.delete(id)) {
                throw notFound(id);
            }

            audit.record(
                    describe(AuditEvent.builder(DELETE, AuditOutcome.OK), userId, current)
                            .principal(principal)
                            .detail("certificates-removed", Integer.toString(count))
                            .build());
            return count;
        });
        events.publishEvent(new ClusterChangedEvent(id, true));
    }

    /** A pending cluster: its definition changed by its creator, with no connection. */
    private Cluster updatePending(
            long userId,
            String sessionId,
            boolean admin,
            Cluster current,
            ClusterDefinition definition) {
        requireCreator(userId, admin, current);
        ClusterDefinition d = ClusterChecks.check(definition);

        if (clusters.nameTaken(d.name(), current.id())) {
            throw new RefusedException(
                    RefusedException.Reason.EXISTS, "a cluster named " + d.name() + " exists");
        }

        unlockMethods.requireUnlocked(userId, sessionId);
        Cluster changed = changed(current, d);
        database.inTransaction(() -> {
            if (!clusters.update(changed)) {
                throw notFound(current.id());
            }

            audit.record(
                    describe(AuditEvent.builder(UPDATE, AuditOutcome.OK), userId, changed).build());
            return null;
        });
        return get(userId, admin, current.id());
    }

    private Cluster changed(Cluster current, ClusterDefinition d) {
        return current.toBuilder()
                .name(d.name())
                .nodes(d.nodes())
                .serverCa(d.serverCa())
                .serverIdentity(ClusterChecks.identity(d).orElse(current.serverIdentity()))
                .addressMap(d.addressMap())
                .updatedAt(clock.instant())
                .build();
    }

    /** Pending clusters are seen by UI admins and their creator only. */
    private static boolean sees(long userId, boolean admin, Cluster c) {
        return !c.isPending() || admin || isCreator(userId, c);
    }

    private static boolean isCreator(long userId, Cluster c) {
        return c.createdBy().map(by -> by == userId).orElse(false);
    }

    /** On a pending cluster, only its creator acts; any UI admin once the creator is gone. */
    private static void requireCreator(long userId, boolean admin, Cluster c) {
        if (!isCreator(userId, c) && !(admin && c.createdBy().isEmpty())) {
            throw new RefusedException(
                    RefusedException.Reason.CLUSTER_PENDING,
                    "cluster "
                            + c.id()
                            + " is pending: only the user who added it acts on it until it is"
                            + " active");
        }
    }

    /** A current proof of admin on {@code *} (cached up to the cache time, else read now). */
    private Rights requireAdmin(long userId, String sessionId, Cluster cluster, String action) {
        Rights proof = rights.me(userId, sessionId, cluster.id(), false);

        if (!proof.admin()) {
            audit.record(
                    AuditEvent.builder(action, AuditOutcome.DENIED)
                            .userId(userId)
                            .target(Long.toString(cluster.id()))
                            .clusterId(cluster.id())
                            .principal(proof.principal())
                            .detail("reason", RefusedException.Reason.NOT_ADMIN.id())
                            .build());
            throw notAdmin(proof);
        }

        return proof;
    }

    /**
     * The refusal of a certificate not proven admin on {@code *}, with what to run.
     *
     * @param proof the rights read
     * @return 403 {@code not-admin}
     */
    public static RefusedException notAdmin(Rights proof) {
        String message =
                proof.principal()
                        + " is not admin on * on this cluster"
                        + (proof.rightsKnown()
                                ? ""
                                : " (the cluster did not let it read its rules)")
                        + (proof.bootstrapOnly() ? BOOTSTRAP : "")
                        + RULE_HINT;
        return new RefusedException(RefusedException.Reason.NOT_ADMIN, message);
    }

    private static AuditEvent.Builder describe(AuditEvent.Builder b, long userId, Cluster c) {
        return b.userId(userId)
                .target(c.id() == 0 ? null : Long.toString(c.id()))
                .clusterId(c.id() == 0 ? null : c.id())
                .detail("name", c.name())
                .detail("mode", c.mode().id())
                .detail("state", c.state().id())
                .detail("nodes", String.join(",", c.nodes()))
                .detail("identity", c.serverIdentity())
                .detail("ca-fingerprints", ClusterChecks.caFingerprints(c.serverCa()))
                .detail("map-size", Integer.toString(c.addressMap().size()));
    }

    private static RefusedException notFound(long id) {
        return new RefusedException(RefusedException.Reason.NOT_FOUND, "no cluster " + id);
    }
}
