package com.ratchetrelay.ui.rights;

import com.ratchetrelay.client.exception.ErrorCode;
import com.ratchetrelay.client.exception.ServerException;
import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.cert.CertificateChanged;
import com.ratchetrelay.ui.cert.UserCertificate;
import com.ratchetrelay.ui.cert.UserCertificates;
import com.ratchetrelay.ui.cluster.ClusterChanged;
import com.ratchetrelay.ui.connect.AccessSettings;
import com.ratchetrelay.ui.connect.ClusterConnections;
import com.ratchetrelay.ui.store.ClusterRepository;
import com.ratchetrelay.ui.user.SessionLocked;
import com.ratchetrelay.ui.user.UserSessionsEnded;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionIdListener;
import jakarta.servlet.http.HttpSessionListener;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.event.EventListener;

/**
 * The {@link RightsService}. Its cache entries go when the session ends, locks or changes id, when
 * the user's sessions end, when the certificate is replaced or deleted, and when the cluster
 * changes. A bean: Spring Boot registers it with the servlet container as a session listener.
 */
public final class DefaultRightsService
        implements RightsService, HttpSessionListener, HttpSessionIdListener {

    private final ClusterRepository clusters;
    private final UserCertificates certificates;
    private final ClusterConnections connections;
    private final Clock clock;
    private final AccessSettings settings;
    private final Map<Key, Cached> cache = new ConcurrentHashMap<>();

    /**
     * @param clusters the cluster entries
     * @param certificates the users' certificates (the stored proof)
     * @param connections calls to the clusters
     * @param clock the clock
     * @param settings the settings (how long rights are cached)
     */
    public DefaultRightsService(
            ClusterRepository clusters,
            UserCertificates certificates,
            ClusterConnections connections,
            Clock clock,
            AccessSettings settings) {
        this.clusters = clusters;
        this.certificates = certificates;
        this.connections = connections;
        this.clock = clock;
        this.settings = settings;
    }

    @Override
    public Rights me(long userId, String sessionId, long clusterId, boolean refresh) {
        if (clusters.find(clusterId).isEmpty()) {
            throw new RefusedException(
                    RefusedException.Reason.NOT_FOUND, "no cluster " + clusterId);
        }

        UserCertificate certificate =
                certificates
                        .find(userId, clusterId)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NO_CERTIFICATE,
                                        "you have no certificate for cluster " + clusterId));
        Key key = new Key(sessionId, clusterId);
        Cached hit = cache.get(key);
        Instant now = clock.instant();

        if (!refresh
                && hit != null
                && hit.userId == userId
                && hit.rights.principal().equals(certificate.info().spiffeId())
                && hit.rights.checkedAt().plus(settings.current().rightsCache()).isAfter(now)) {
            return hit.rights;
        }

        String principal = certificate.info().spiffeId();
        Rights rights =
                connections.call(
                        userId,
                        sessionId,
                        clusterId,
                        client -> {
                            try {
                                return Rights.from(
                                        clusterId,
                                        principal,
                                        client.admin().acls().list(),
                                        clock.instant());
                            } catch (ServerException e) {
                                if (e.errorCode() == ErrorCode.DENIED) {
                                    return Rights.unknown(clusterId, principal, clock.instant());
                                }

                                throw e;
                            }
                        });
        certificates.recordProof(userId, rights);
        cache.put(key, new Cached(userId, rights));
        return rights;
    }

    @Override
    public void remember(long userId, String sessionId, Rights rights) {
        cache.put(new Key(sessionId, rights.clusterId()), new Cached(userId, rights));
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent se) {
        dropSession(se.getSession().getId());
    }

    @Override
    public void sessionIdChanged(HttpSessionEvent event, String oldSessionId) {
        dropSession(oldSessionId);
    }

    /**
     * @param event a session locked
     */
    @EventListener
    public void sessionLocked(SessionLocked event) {
        dropSession(event.sessionId());
    }

    /**
     * @param event a user's sessions ended (but one kept)
     */
    @EventListener
    public void userSessionsEnded(UserSessionsEnded event) {
        String keep = event.keepSessionId().orElse(null);
        cache.entrySet()
                .removeIf(e ->
                        e.getValue().userId == event.userId()
                                && !e.getKey().sessionId.equals(keep));
    }

    /**
     * @param event a certificate replaced or deleted
     */
    @EventListener
    public void certificateChanged(CertificateChanged event) {
        cache.entrySet()
                .removeIf(e ->
                        e.getValue().userId == event.userId()
                                && e.getKey().clusterId == event.clusterId());
    }

    /**
     * @param event a cluster changed or removed
     */
    @EventListener
    public void clusterChanged(ClusterChanged event) {
        cache.keySet().removeIf(k -> k.clusterId == event.clusterId());
    }

    /**
     * @return how many entries are cached (for tests)
     */
    public int size() {
        return cache.size();
    }

    private void dropSession(String sessionId) {
        cache.keySet().removeIf(k -> k.sessionId.equals(sessionId));
    }

    private static final class Key {

        private final String sessionId;
        private final long clusterId;

        private Key(String sessionId, long clusterId) {
            this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
            this.clusterId = clusterId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && k.clusterId == clusterId && k.sessionId.equals(sessionId);
        }

        @Override
        public int hashCode() {
            return sessionId.hashCode() * 31 + Long.hashCode(clusterId);
        }
    }

    private static final class Cached {

        private final long userId;
        private final Rights rights;

        private Cached(long userId, Rights rights) {
            this.userId = userId;
            this.rights = rights;
        }
    }
}
