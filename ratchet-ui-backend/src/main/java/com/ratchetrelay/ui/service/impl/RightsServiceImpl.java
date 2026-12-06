package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.client.exception.ErrorCode;
import com.ratchetrelay.client.exception.ServerException;
import com.ratchetrelay.ui.config.ClusterConnections;
import com.ratchetrelay.ui.event.CertificateChangedEvent;
import com.ratchetrelay.ui.event.ClusterChangedEvent;
import com.ratchetrelay.ui.event.SessionLockedEvent;
import com.ratchetrelay.ui.event.UserSessionsEndedEvent;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.Rights;
import com.ratchetrelay.ui.model.acl.RightsChange;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.repository.AclRepository;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.UserCertificateService;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionIdListener;
import jakarta.servlet.http.HttpSessionListener;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;

/**
 * The {@link RightsService}. Its cache entries go when the session ends, locks or changes id, when
 * the user's sessions end, when the certificate is replaced or deleted, and when the cluster
 * changes. The rights {@code /me} answered and the marks go at the same times, but for a lock (the
 * recheck at unlock compares with them) and a cluster changed but not removed. A bean: Spring Boot
 * registers it with the servlet container as a session listener.
 */
public final class RightsServiceImpl
        implements RightsService, HttpSessionListener, HttpSessionIdListener, AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(RightsServiceImpl.class);

    private final ClusterRepository clusters;
    private final UserCertificateService certificates;
    private final ClusterConnections connections;
    private final Clock clock;
    private final AccessSettingService settings;
    private final AclRepository acls;
    private final Duration deniedWait;
    private final Map<Key, Cached> cache = new ConcurrentHashMap<>();
    private final Map<Key, Cached> shown = new ConcurrentHashMap<>();
    private final Map<Key, Mark> marks = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    /**
     * @param clusters the cluster entries
     * @param certificates the users' certificates (the stored proof)
     * @param connections calls to the clusters
     * @param clock the clock
     * @param settings the settings (how long rights are cached)
     * @param acls reads the ACL table through a client
     * @param deniedWait how long a refresh after a denial is waited for
     */
    public RightsServiceImpl(
            ClusterRepository clusters,
            UserCertificateService certificates,
            ClusterConnections connections,
            Clock clock,
            AccessSettingService settings,
            AclRepository acls,
            Duration deniedWait) {
        this.clusters = clusters;
        this.certificates = certificates;
        this.connections = connections;
        this.clock = clock;
        this.settings = settings;
        this.acls = acls;
        this.deniedWait = deniedWait;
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
                                        clusterId, principal, acls.list(client), clock.instant());
                            } catch (ServerException e) {
                                if (e.errorCode() == ErrorCode.DENIED) {
                                    return Rights.unknown(clusterId, principal, clock.instant());
                                }

                                throw e;
                            }
                        });
        certificates.recordProof(userId, rights);
        cache.put(key, new Cached(userId, rights));
        Cached before = shown.get(key);

        if (before != null && before.userId == userId && rights.lostAgainst(before.rights)) {
            marks.putIfAbsent(key, new Mark(userId, new RightsChange(clusterId, clock.instant())));
        }

        return rights;
    }

    @Override
    public Rights meForBrowser(long userId, String sessionId, long clusterId, boolean refresh) {
        Rights rights = me(userId, sessionId, clusterId, refresh);
        Key key = new Key(sessionId, clusterId);
        shown.put(key, new Cached(userId, rights));
        marks.remove(key);
        return rights;
    }

    @Override
    public List<RightsChange> rightsChanged(long userId, String sessionId) {
        List<RightsChange> out = new ArrayList<>();

        for (Map.Entry<Key, Mark> e : marks.entrySet()) {
            if (e.getKey().sessionId.equals(sessionId) && e.getValue().userId == userId) {
                out.add(e.getValue().change);
            }
        }

        out.sort(Comparator.comparingLong(RightsChange::clusterId));
        return out;
    }

    @Override
    public boolean refreshAfterDenied(long userId, String sessionId, long clusterId) {
        Cached before = cache.remove(new Key(sessionId, clusterId));
        Future<Rights> refresh = executor.submit(() -> me(userId, sessionId, clusterId, true));
        Rights after;

        try {
            after = refresh.get(deniedWait.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            // Left running: when it answers it still records the proof and fills the cache.
            LOG.info(
                    "Rights of user {} on cluster {} after a denial: no answer within {} ms",
                    userId,
                    clusterId,
                    deniedWait.toMillis());
            return true;
        } catch (ExecutionException e) {
            LOG.info(
                    "Rights of user {} on cluster {} after a denial could not be read ({})",
                    userId,
                    clusterId,
                    why(e.getCause()));
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return true;
        }

        return before == null || before.userId != userId || !before.rights.sameRightsAs(after);
    }

    /** Stops refreshes still running (at shutdown). */
    @Override
    public void close() {
        executor.shutdownNow();
    }

    // The reason or the class only: an exception's text is not logged here.
    private static String why(Throwable t) {
        return t instanceof RefusedException r ? r.reason().id() : t.getClass().getSimpleName();
    }

    @Override
    public void remember(long userId, String sessionId, Rights rights) {
        cache.put(new Key(sessionId, rights.clusterId()), new Cached(userId, rights));
    }

    @Override
    public void forget(String sessionId, long clusterId) {
        cache.remove(new Key(sessionId, clusterId));
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent se) {
        dropSession(se.getSession().getId());
        dropShown(se.getSession().getId());
    }

    @Override
    public void sessionIdChanged(HttpSessionEvent event, String oldSessionId) {
        dropSession(oldSessionId);
        dropShown(oldSessionId);
    }

    /**
     * @param event a session locked
     */
    @EventListener
    public void sessionLocked(SessionLockedEvent event) {
        dropSession(event.sessionId());
    }

    /**
     * @param event a user's sessions ended (but one kept)
     */
    @EventListener
    public void userSessionsEnded(UserSessionsEndedEvent event) {
        String keep = event.keepSessionId().orElse(null);
        cache.entrySet()
                .removeIf(e ->
                        e.getValue().userId == event.userId()
                                && !e.getKey().sessionId.equals(keep));
        shown.entrySet()
                .removeIf(e ->
                        e.getValue().userId == event.userId()
                                && !e.getKey().sessionId.equals(keep));
        marks.entrySet()
                .removeIf(e ->
                        e.getValue().userId == event.userId()
                                && !e.getKey().sessionId.equals(keep));
    }

    /**
     * @param event a certificate replaced or deleted
     */
    @EventListener
    public void certificateChanged(CertificateChangedEvent event) {
        cache.entrySet()
                .removeIf(e ->
                        e.getValue().userId == event.userId()
                                && e.getKey().clusterId == event.clusterId());
        shown.entrySet()
                .removeIf(e ->
                        e.getValue().userId == event.userId()
                                && e.getKey().clusterId == event.clusterId());
        marks.entrySet()
                .removeIf(e ->
                        e.getValue().userId == event.userId()
                                && e.getKey().clusterId == event.clusterId());
    }

    /**
     * @param event a cluster changed or removed
     */
    @EventListener
    public void clusterChanged(ClusterChangedEvent event) {
        cache.keySet().removeIf(k -> k.clusterId == event.clusterId());

        if (event.removed()) {
            shown.keySet().removeIf(k -> k.clusterId == event.clusterId());
            marks.keySet().removeIf(k -> k.clusterId == event.clusterId());
        }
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

    private void dropShown(String sessionId) {
        shown.keySet().removeIf(k -> k.sessionId.equals(sessionId));
        marks.keySet().removeIf(k -> k.sessionId.equals(sessionId));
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

    private static final class Mark {

        private final long userId;
        private final RightsChange change;

        private Mark(long userId, RightsChange change) {
            this.userId = userId;
            this.change = change;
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
