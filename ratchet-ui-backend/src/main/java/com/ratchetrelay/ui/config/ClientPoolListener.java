package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.event.CertificateChangedEvent;
import com.ratchetrelay.ui.event.ClusterChangedEvent;
import com.ratchetrelay.ui.event.IssuerChangedEvent;
import com.ratchetrelay.ui.event.SessionLockedEvent;
import com.ratchetrelay.ui.event.UserSessionsEndedEvent;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionIdListener;
import jakarta.servlet.http.HttpSessionListener;
import org.springframework.context.event.EventListener;

/**
 * Closes pooled clients when what they stand on ends: a session destroyed (sign-out, expiry, ended
 * by {@code SessionUserFilter}) or given a new id (a sign-in unlocks again), a user's sessions
 * ended, a session locked, a certificate replaced or deleted, a cluster changed or removed, a
 * cluster's issuer changed. A bean: Spring Boot registers it with the servlet container.
 */
public final class ClientPoolListener implements HttpSessionListener, HttpSessionIdListener {

    private final ClientPool pool;

    /**
     * @param pool the pool
     */
    public ClientPoolListener(ClientPool pool) {
        this.pool = pool;
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent se) {
        pool.closeSession(se.getSession().getId());
    }

    @Override
    public void sessionIdChanged(HttpSessionEvent event, String oldSessionId) {
        pool.closeSession(oldSessionId);
    }

    /**
     * @param event a user's sessions ended (but one kept)
     */
    @EventListener
    public void userSessionsEnded(UserSessionsEndedEvent event) {
        pool.closeUser(event.userId(), event.keepSessionId().orElse(null));
    }

    /**
     * @param event a session locked
     */
    @EventListener
    public void sessionLocked(SessionLockedEvent event) {
        pool.closeSession(event.sessionId());
    }

    /**
     * @param event a certificate replaced or deleted
     */
    @EventListener
    public void certificateChanged(CertificateChangedEvent event) {
        pool.closeUserCluster(event.userId(), event.clusterId());
    }

    /**
     * @param event a cluster changed or removed
     */
    @EventListener
    public void clusterChanged(ClusterChangedEvent event) {
        pool.closeCluster(event.clusterId());
    }

    /**
     * @param event a cluster's issuer changed
     */
    @EventListener
    public void issuerChanged(IssuerChangedEvent event) {
        pool.closeCluster(event.clusterId());
    }
}
