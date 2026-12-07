package com.ratchetrelay.ui.repository;

import com.ratchetrelay.ui.model.recovery.RecoveryRun;
import com.ratchetrelay.ui.model.recovery.RecoverySummary;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Recovery runs ({@code recovery_run}) and what the recovery summary reads. */
public interface RecoveryRepository {

  /**
   * Records a run starting.
   *
   * @param at when it started
   * @return the run
   */
  RecoveryRun start(Instant at);

  /**
   * A run.
   *
   * @param id the run's id
   * @return the run, empty when unknown
   */
  Optional<RecoveryRun> find(long id);

  /**
   * Marks a run finished, once.
   *
   * @param id the run's id
   * @param at when it finished
   * @param clientAddress the client that finished it, or null
   * @return false when the run is unknown or finished already
   */
  boolean finish(long id, Instant at, String clientAddress);

  /**
   * The users holding a certificate with {@code admin} on {@code *}, with those clusters.
   *
   * @return the admins, in user id order, their clusters in id order
   */
  List<RecoverySummary.Admin> admins();
}
