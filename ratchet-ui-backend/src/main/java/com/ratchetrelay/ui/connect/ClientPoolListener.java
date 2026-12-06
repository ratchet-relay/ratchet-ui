package com.ratchetrelay.ui.connect;

import com.ratchetrelay.ui.cert.CertificateChanged;
import com.ratchetrelay.ui.cluster.ClusterChanged;
import com.ratchetrelay.ui.user.SessionLocked;
import com.ratchetrelay.ui.user.UserSessionsEnded;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionIdListener;
import jakarta.servlet.http.HttpSessionListener;
import org.springframework.context.event.EventListener;

/**
 * Closes pooled clients when what they stand on ends: a session destroyed (sign-out, expiry, ended by
 * {@code SessionUserFilter}) or given a new id (a sign-in unlocks again), a user's sessions ended, a session
 * locked, a certificate replaced or deleted, a cluster changed or removed. A bean: Spring Boot registers it
 * with the servlet container.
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
    public void userSessionsEnded(UserSessionsEnded event) {
        pool.closeUser(event.userId(), event.keepSessionId().orElse(null));
    }

    /**
     * @param event a session locked
     */
    @EventListener
    public void sessionLocked(SessionLocked event) {
        pool.closeSession(event.sessionId());
    }

    /**
     * @param event a certificate replaced or deleted
     */
    @EventListener
    public void certificateChanged(CertificateChanged event) {
        pool.closeUserCluster(event.userId(), event.clusterId());
    }

    /**
     * @param event a cluster changed or removed
     */
    @EventListener
    public void clusterChanged(ClusterChanged event) {
        pool.closeCluster(event.clusterId());
    }
}
