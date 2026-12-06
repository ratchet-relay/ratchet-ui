package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.event.UserSessionsEndedEvent;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionIdListener;
import jakarta.servlet.http.HttpSessionListener;
import org.springframework.context.event.EventListener;

/**
 * Locks sessions that end: a session destroyed (sign-out, expiry, ended by {@code
 * SessionUserFilter}), a session whose id changes (a new sign-in unlocks again), and every session
 * of a user at a {@link UserSessionsEndedEvent}. A bean: Spring Boot registers it with the servlet
 * container.
 */
public final class UnlockedKeysListener implements HttpSessionListener, HttpSessionIdListener {

    private final UnlockedKeys keys;

    /**
     * @param keys the unlocked keys
     */
    public UnlockedKeysListener(UnlockedKeys keys) {
        this.keys = keys;
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent se) {
        keys.drop(se.getSession().getId());
    }

    @Override
    public void sessionIdChanged(HttpSessionEvent event, String oldSessionId) {
        keys.drop(oldSessionId);
    }

    /**
     * Locks a user's sessions but the one kept.
     *
     * @param event the event
     */
    @EventListener
    public void usersSessionsEnded(UserSessionsEndedEvent event) {
        keys.dropUser(event.userId(), event.keepSessionId().orElse(null));
    }
}
