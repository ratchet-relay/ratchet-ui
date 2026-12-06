package com.ratchetrelay.ui.audit;

import java.time.Instant;
import java.util.List;

/**
 * The audit log (a table). An event recorded inside {@code Database#inTransaction} commits or rolls back
 * with the change it describes. Before the database exists (setup steps 1 and 2), events wait in memory
 * and are written when it opens.
 */
public interface AuditLog {

    /**
     * Records an event. Fills in the time and the current request's client address when left out.
     *
     * @param event the event
     */
    void record(AuditEvent event);

    /**
     * Reads events, newest first.
     *
     * @param query which
     * @return the events; empty before the database exists
     */
    List<AuditEvent> find(AuditQuery query);

    /**
     * Deletes events older than a time (the retention job).
     *
     * @param cut events before this time go
     * @return how many went; 0 before the database exists
     */
    int deleteBefore(Instant cut);
}
