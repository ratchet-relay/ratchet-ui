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
 * Drops session certificates when what they stand on ends, as {@link ClientPoolListener} closes the
 * clients built over them: a session destroyed or given a new id, a user's sessions ended, a
 * session locked, an enrollment replaced or deleted, a cluster changed or removed, a cluster's
 * issuer changed. A bean: Spring Boot registers it with the servlet container.
 */
public final class SessionCertificatesListener
        implements HttpSessionListener, HttpSessionIdListener {

    private final SessionCertificates certificates;

    /**
     * @param certificates the session certificates
     */
    public SessionCertificatesListener(SessionCertificates certificates) {
        this.certificates = certificates;
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent se) {
        certificates.drop(se.getSession().getId());
    }

    @Override
    public void sessionIdChanged(HttpSessionEvent event, String oldSessionId) {
        certificates.drop(oldSessionId);
    }

    /**
     * @param event a user's sessions ended (but one kept)
     */
    @EventListener
    public void userSessionsEnded(UserSessionsEndedEvent event) {
        certificates.dropUser(event.userId(), event.keepSessionId().orElse(null));
    }

    /**
     * @param event a session locked
     */
    @EventListener
    public void sessionLocked(SessionLockedEvent event) {
        certificates.drop(event.sessionId());
    }

    /**
     * @param event an enrollment or certificate replaced or deleted
     */
    @EventListener
    public void certificateChanged(CertificateChangedEvent event) {
        certificates.dropUserCluster(event.userId(), event.clusterId());
    }

    /**
     * @param event a cluster changed or removed
     */
    @EventListener
    public void clusterChanged(ClusterChangedEvent event) {
        certificates.dropCluster(event.clusterId());
    }

    /**
     * @param event a cluster's issuer changed
     */
    @EventListener
    public void issuerChanged(IssuerChangedEvent event) {
        certificates.dropCluster(event.clusterId());
    }
}
