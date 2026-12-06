package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.ui.config.SessionCertificates;
import com.ratchetrelay.ui.crypto.CertificateMinter;
import com.ratchetrelay.ui.crypto.IssuerSigner;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.certificate.ClientKey;
import com.ratchetrelay.ui.model.certificate.SessionCertificate;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.IssuerService;
import com.ratchetrelay.ui.service.impl.CertificateUploadServiceImpl;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The {@link SessionCertificates} in a map of slots, one per (session, cluster); a slot is locked
 * while its certificate is made or renewed, so concurrent callers wait for one. A certificate lasts
 * {@code issuer.session-cert-minutes} (read at each issuance), cut to the enrolled certificate's
 * and the intermediate's ends, and is due for renewal at two thirds of the life it was given.
 */
public final class SessionCertificatesImpl implements SessionCertificates {

    private static final Logger LOG = LoggerFactory.getLogger(SessionCertificatesImpl.class);
    private static final String ISSUED = "certificate.session-issued";

    private final Map<String, Slot> slots = new ConcurrentHashMap<>();
    private final UserCertRepository enrollments;
    private final IssuerService issuers;
    private final CertificateMinter minter;
    private final AccessSettingService settings;
    private final AuditService audit;
    private final Clock clock;

    /**
     * @param enrollments the users' enrollments (the SPIFFE ID and its end)
     * @param issuers the clusters' issuers (the signer)
     * @param minter makes the certificates
     * @param settings the lifetime
     * @param audit the audit log
     * @param clock the clock
     */
    public SessionCertificatesImpl(
            UserCertRepository enrollments,
            IssuerService issuers,
            CertificateMinter minter,
            AccessSettingService settings,
            AuditService audit,
            Clock clock) {
        this.enrollments = enrollments;
        this.issuers = issuers;
        this.minter = minter;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public SessionCertificate current(String sessionId, long userId, Cluster cluster) {
        String key = key(sessionId, cluster.id());
        Slot slot = slots.computeIfAbsent(key, k -> new Slot(sessionId));

        synchronized (slot) {
            SessionCertificate c = slot.certificate;
            Instant now = clock.instant();

            if (c != null && c.userId() == userId && !c.isDue(now)) {
                return c;
            }

            boolean first = c == null || c.userId() != userId;

            try {
                SessionCertificate made = make(userId, cluster, first);
                slot.certificate = made;
                return made;
            } catch (RuntimeException e) {
                // A failed renewal keeps nothing either: the next call tries again from scratch.
                slots.remove(key, slot);
                slot.certificate = null;
                throw e;
            }
        }
    }

    @Override
    public Optional<SessionCertificate> find(String sessionId, long clusterId) {
        Slot slot = slots.get(key(sessionId, clusterId));

        if (slot == null) {
            return Optional.empty();
        }

        synchronized (slot) {
            return Optional.ofNullable(slot.certificate);
        }
    }

    @Override
    public void put(String sessionId, SessionCertificate certificate) {
        Slot slot =
                slots.computeIfAbsent(
                        key(sessionId, certificate.clusterId()), k -> new Slot(sessionId));

        synchronized (slot) {
            slot.certificate = certificate;
        }
    }

    @Override
    public void drop(String sessionId) {
        removeIf((s, c) -> s.sessionId.equals(sessionId));
    }

    @Override
    public void dropUser(long userId, String keep) {
        removeIf((s, c) -> c.userId() == userId && !s.sessionId.equals(keep));
    }

    @Override
    public void dropUserCluster(long userId, long clusterId) {
        removeIf((s, c) -> c.userId() == userId && c.clusterId() == clusterId);
    }

    @Override
    public void dropCluster(long clusterId) {
        removeIf((s, c) -> c.clusterId() == clusterId);
    }

    @Override
    public int size() {
        int n = 0;

        for (Slot s : slots.values()) {
            synchronized (s) {
                n += s.certificate == null ? 0 : 1;
            }
        }

        return n;
    }

    @Override
    public SessionCertificate mint(
            long userId, long clusterId, String spiffeId, Instant enrolledNotAfter) {
        Instant now = clock.instant();
        IssuerSigner signer = issuers.signer(clusterId);
        Instant notAfter = now.plus(settings.current().sessionCertificate());
        notAfter = earliest(notAfter, enrolledNotAfter);
        notAfter = earliest(notAfter, signer.notAfter());

        if (!notAfter.isAfter(now)) {
            throw new RefusedException(
                    RefusedException.Reason.CERTIFICATE_EXPIRED,
                    "your certificate for cluster " + clusterId + " has expired: enroll again",
                    Map.of("notAfter", enrolledNotAfter.toString()));
        }

        ClientKey key =
                minter.sessionCertificate(signer.key(), signer.intermediate(), spiffeId, notAfter);
        Duration life = Duration.between(now, notAfter);
        return SessionCertificate.builder()
                .userId(userId)
                .clusterId(clusterId)
                .spiffeId(spiffeId)
                .privateKey(key.privateKey())
                .chain(key.chain())
                .serial(key.chain().get(0).getSerialNumber())
                .notAfter(notAfter)
                .renewAt(now.plus(life.multipliedBy(2).dividedBy(3)))
                .build();
    }

    private SessionCertificate make(long userId, Cluster cluster, boolean first) {
        long clusterId = cluster.id();

        try {
            UserCertificate enrolled =
                    enrollments
                            .find(userId, clusterId)
                            .orElseThrow(() ->
                                    new RefusedException(
                                            RefusedException.Reason.NO_CERTIFICATE,
                                            "you have not enrolled on cluster " + clusterId,
                                            Map.of("enroll", true)));
            SessionCertificate made =
                    mint(userId, clusterId, enrolled.info().spiffeId(), enrolled.info().notAfter());

            if (first) {
                audit.record(issued(made));
            } else {
                LOG.info(
                        "Session certificate renewed: user {}, cluster {}, serial {}, until {}",
                        userId,
                        clusterId,
                        made.serialHex(),
                        made.notAfter());
            }

            return made;
        } catch (RuntimeException e) {
            String reason =
                    e instanceof RefusedException r
                            ? r.reason().id()
                            : e.getClass().getSimpleName();

            if (first) {
                audit.record(
                        event(AuditOutcome.FAILED, userId, clusterId, null)
                                .detail("reason", reason)
                                .build());
            } else {
                LOG.warn(
                        "Session certificate not renewed: user {}, cluster {}: {}",
                        userId,
                        clusterId,
                        reason);
            }

            throw e;
        }
    }

    /**
     * The audit row of a (session, cluster)'s first certificate.
     *
     * @param made the certificate
     * @return {@code certificate.session-issued}, ok
     */
    public static AuditEvent issued(SessionCertificate made) {
        return event(AuditOutcome.OK, made.userId(), made.clusterId(), made.spiffeId())
                .detail("serial", made.serialHex())
                .detail("not-after", made.notAfter().toString())
                .detail(
                        "issuer-fingerprint",
                        CertificateUploadServiceImpl.fingerprint(made.intermediate()))
                .build();
    }

    private void removeIf(SlotMatch match) {
        slots.entrySet()
                .removeIf(e -> {
                    Slot s = e.getValue();

                    synchronized (s) {
                        return s.certificate != null && match.test(s, s.certificate);
                    }
                });
    }

    private static AuditEvent.Builder event(
            AuditOutcome outcome, long userId, long clusterId, String principal) {
        return AuditEvent.builder(ISSUED, outcome)
                .userId(userId)
                .target(Long.toString(clusterId))
                .clusterId(clusterId)
                .principal(principal);
    }

    private static Instant earliest(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static String key(String sessionId, long clusterId) {
        return clusterId + ":" + sessionId;
    }

    /** What a drop matches. */
    @FunctionalInterface
    private interface SlotMatch {

        boolean test(Slot slot, SessionCertificate certificate);
    }

    /** One (session, cluster): its certificate, null until made; locked while it is made. */
    private static final class Slot {

        private final String sessionId;
        private SessionCertificate certificate;

        private Slot(String sessionId) {
            this.sessionId = sessionId;
        }
    }
}
