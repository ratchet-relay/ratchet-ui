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
   * Claims a run's recovery account: succeeds while the run has none, or has this user already.
   *
   * @param runId the run
   * @param userId the user
   * @return false when the run is unknown, finished, or has another recovery account
   */
  boolean claim(long runId, long userId);

  /**
   * Marks a run finished, once.
   *
   * @param id the run's id
   * @param at when it finished
   * @param clientAddress the client that finished it, or null
   * @param clearedUserIds the users whose admin certificates finishing cleared; null when it did
   *     not clear (an empty list: it cleared, and there were none)
   * @return false when the run is unknown or finished already
   */
  boolean finish(long id, Instant at, String clientAddress, List<Long> clearedUserIds);

  /**
   * The runs a user has not dismissed the banner of: every run but those it claimed, in id order.
   * The running run is among them; the caller leaves it out.
   *
   * @param userId the user
   * @return the runs
   */
  List<RecoveryRun> unseen(long userId);

  /**
   * Records that a user dismissed a run's banner; nothing when it had already.
   *
   * @param runId the run
   * @param userId the user
   * @param at when
   * @return false when the run is unknown
   */
  boolean markSeen(long runId, long userId, Instant at);

  /**
   * The users holding a certificate with {@code admin} on {@code *}, with those clusters.
   *
   * @return the admins, in user id order, their clusters in id order
   */
  List<RecoverySummary.Admin> admins();
}
