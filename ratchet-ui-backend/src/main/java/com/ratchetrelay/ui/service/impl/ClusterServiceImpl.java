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
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.CertificateUploadService;
import com.ratchetrelay.ui.service.ClientKeyService;
import com.ratchetrelay.ui.service.ClusterService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import com.ratchetrelay.ui.service.UserCertificateService;
import com.ratchetrelay.ui.support.CheckedConnection;
import com.ratchetrelay.ui.support.ClusterChecks;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.context.ApplicationEventPublisher;

/** The {@link ClusterService}. Audited: create, update, delete, each ok, denied or failed. */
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
    private final ClientKeyService keys;
    private final ClientFactory factory;
    private final ClientPool pool;
    private final RightsService rights;
    private final UnlockMethodService unlockMethods;
    private final AuditService audit;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    /**
     * @param database the database (transactions)
     * @param clusters the cluster entries
     * @param certificateRows the stored certificates (counts)
     * @param certificates the users' certificates
     * @param uploads the upload checks
     * @param keys the users' keys (a change is tried with the caller's)
     * @param factory builds clients
     * @param pool the sessions' clients
     * @param rights the users' rights (the proof of admin on {@code *})
     * @param unlockMethods the unlock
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
            ClientKeyService keys,
            ClientFactory factory,
            ClientPool pool,
            RightsService rights,
            UnlockMethodService unlockMethods,
            AuditService audit,
            Clock clock,
            ApplicationEventPublisher events) {
        this.database = database;
        this.clusters = clusters;
        this.certificateRows = certificateRows;
        this.certificates = certificates;
        this.uploads = uploads;
        this.keys = keys;
        this.factory = factory;
        this.pool = pool;
        this.rights = rights;
        this.unlockMethods = unlockMethods;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
    }

    @Override
    public List<Cluster> list() {
        return clusters.list();
    }

    @Override
    public Cluster get(long id) {
        return clusters.find(id).orElseThrow(() -> notFound(id));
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
                        "mode: only uploaded for now; issued comes in a later version");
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
                                d.serverIdentity()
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
    public Cluster update(long userId, String sessionId, long id, ClusterDefinition definition) {
        Cluster current = get(id);
        Rights proof = requireAdmin(userId, sessionId, current, UPDATE);
        ClusterDefinition d = ClusterChecks.check(definition);

        if (clusters.nameTaken(d.name(), id)) {
            throw new RefusedException(
                    RefusedException.Reason.EXISTS, "a cluster named " + d.name() + " exists");
        }

        Cluster changed =
                current.toBuilder()
                        .name(d.name())
                        .nodes(d.nodes())
                        .serverCa(d.serverCa())
                        .serverIdentity(d.serverIdentity().orElse(current.serverIdentity()))
                        .addressMap(d.addressMap())
                        .updatedAt(clock.instant())
                        .build();

        try {
            RatchetClient trial = factory.connect(changed, keys.key(userId, sessionId, id));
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
        return get(id);
    }

    @Override
    public void delete(long userId, String sessionId, long id) {
        Cluster current = get(id);
        Rights proof = requireAdmin(userId, sessionId, current, DELETE);
        database.inTransaction(() -> {
            int count = certificateRows.countForCluster(id);

            if (!clusters.delete(id)) {
                throw notFound(id);
            }

            audit.record(
                    describe(AuditEvent.builder(DELETE, AuditOutcome.OK), userId, current)
                            .principal(proof.principal())
                            .detail("certificates-removed", Integer.toString(count))
                            .build());
            return count;
        });
        events.publishEvent(new ClusterChangedEvent(id, true));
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

    private static RefusedException notAdmin(Rights proof) {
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
                .detail("nodes", String.join(",", c.nodes()))
                .detail("identity", c.serverIdentity())
                .detail("ca-fingerprints", ClusterChecks.caFingerprints(c.serverCa()))
                .detail("map-size", Integer.toString(c.addressMap().size()));
    }

    private static RefusedException notFound(long id) {
        return new RefusedException(RefusedException.Reason.NOT_FOUND, "no cluster " + id);
    }
}
