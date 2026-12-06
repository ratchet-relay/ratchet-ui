package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.repository.AuditRepository;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** The {@link AuditService} over the {@link AuditRepository}. */
public final class AuditServiceImpl implements AuditService {

    /**
     * Events kept in memory before the database exists; later ones go to the application log only.
     */
    static final int MAX_WAITING = 1000;

    private static final Logger LOG = LoggerFactory.getLogger(AuditServiceImpl.class);

    private final Database database;
    private final AuditRepository events;
    private final Clock clock;
    private final ReentrantLock lock = new ReentrantLock();
    private final List<AuditEvent> waiting = new ArrayList<>();
    private int dropped;

    /**
     * @param database the database (opened later than this log is made)
     * @param events the audit table
     * @param clock the clock
     */
    public AuditServiceImpl(Database database, AuditRepository events, Clock clock) {
        this.database = database;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public void record(AuditEvent event) {
        AuditEvent complete =
                event.completed(null, clock.instant(), currentClient(), currentUser());
        lock.lock();

        try {
            if (!database.isOpen()) {
                if (waiting.size() < MAX_WAITING) {
                    waiting.add(complete);
                } else {
                    dropped++;
                    LOG.warn(
                            "Audit event not kept (no database yet, {} waiting): {}",
                            MAX_WAITING,
                            complete);
                }

                return;
            }

            flushWaiting();
        } finally {
            lock.unlock();
        }

        events.insert(complete);
    }

    @Override
    public List<AuditEvent> find(AuditQuery query) {
        if (!database.isOpen()) {
            return List.of();
        }

        lock.lock();

        try {
            flushWaiting();
        } finally {
            lock.unlock();
        }

        return events.find(query);
    }

    @Override
    public int deleteBefore(Instant cut) {
        if (!database.isOpen()) {
            return 0;
        }

        return events.deleteBefore(cut);
    }

    /** Writes the events kept from before the database existed. Runs under the lock. */
    private void flushWaiting() {
        if (waiting.isEmpty() && dropped == 0) {
            return;
        }

        List<AuditEvent> batch = new ArrayList<>(waiting);
        int lost = dropped;
        waiting.clear();
        dropped = 0;

        for (AuditEvent e : batch) {
            events.insert(e);
        }

        if (lost > 0) {
            events.insert(
                    AuditEvent.builder("audit.dropped", AuditOutcome.FAILED)
                            .at(clock.instant())
                            .error(
                                    lost
                                            + " events before the database existed were not kept (see the application log)")
                            .build());
        }
    }

    /** The signed-in user of the current request, for events that name none. */
    private static Long currentUser() {
        return SessionUser.current().map(SessionUser::id).orElse(null);
    }

    private static String currentClient() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();

        if (attributes instanceof ServletRequestAttributes servlet) {
            HttpServletRequest request = servlet.getRequest();
            return request.getRemoteAddr();
        }

        return null;
    }
}
