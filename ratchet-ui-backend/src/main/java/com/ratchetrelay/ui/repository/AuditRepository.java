package com.ratchetrelay.ui.repository;

import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import java.time.Instant;
import java.util.List;

/** The {@code audit_event} table. Every call needs the database open. */
public interface AuditRepository {

    /**
     * Stores one event. An error longer than 1000 characters is cut.
     *
     * @param event the event, completed (its time set)
     */
    void insert(AuditEvent event);

    /**
     * Events matching a query, newest first.
     *
     * @param query the query
     * @return the events, at most the query's limit
     */
    List<AuditEvent> find(AuditQuery query);

    /**
     * Deletes the events before a time.
     *
     * @param cut the time
     * @return how many were deleted
     */
    int deleteBefore(Instant cut);
}
