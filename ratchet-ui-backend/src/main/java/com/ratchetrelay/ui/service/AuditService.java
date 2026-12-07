package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import java.time.Instant;
import java.util.List;

/**
 * The audit log (a table). An event recorded inside {@code Database#inTransaction} commits or rolls
 * back with the change it describes.
 */
public interface AuditService {

  /**
   * The detail naming the recovery run of the rows a recovery session makes (they name no user).
   */
  String RECOVERY_RUN = "recoveryRun";

  /**
   * Records an event. Fills in the time, the current request's client address and signed-in user
   * when left out; for a recovery session, the detail {@link #RECOVERY_RUN}.
   *
   * @param event the event
   */
  void record(AuditEvent event);

  /**
   * Reads events, newest first.
   *
   * @param query which
   * @return the events
   */
  List<AuditEvent> find(AuditQuery query);

  /**
   * Deletes events older than a time (the retention job).
   *
   * @param cut events before this time go
   * @return how many went
   */
  int deleteBefore(Instant cut);
}
