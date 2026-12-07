package com.ratchetrelay.ui.model.recovery;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** One recovery run, as stored in {@code recovery_run}. */
public final class RecoveryRun {

  private final long id;
  private final Instant startedAt;
  private final Instant finishedAt;
  private final Long claimedUserId;
  private final boolean cleared;
  private final List<Long> clearedUserIds;
  private final String clientAddress;

  /**
   * @param id the run's id
   * @param startedAt when recovery started
   * @param finishedAt when it finished, null while it runs or when it never finished
   * @param claimedUserId the recovery account, null when none was claimed
   * @param cleared whether finishing cleared the other UI admins' certificates
   * @param clearedUserIds the users whose certificates were cleared
   * @param clientAddress the client that finished the run, null before
   */
  public RecoveryRun(
      long id,
      Instant startedAt,
      Instant finishedAt,
      Long claimedUserId,
      boolean cleared,
      List<Long> clearedUserIds,
      String clientAddress) {
    this.id = id;
    this.startedAt = startedAt;
    this.finishedAt = finishedAt;
    this.claimedUserId = claimedUserId;
    this.cleared = cleared;
    this.clearedUserIds = List.copyOf(clearedUserIds);
    this.clientAddress = clientAddress;
  }

  /**
   * @return the run's id
   */
  public long id() {
    return id;
  }

  /**
   * @return when recovery started
   */
  public Instant startedAt() {
    return startedAt;
  }

  /**
   * @return when it finished, empty while it runs or when it never finished
   */
  public Optional<Instant> finishedAt() {
    return Optional.ofNullable(finishedAt);
  }

  /**
   * @return the recovery account, empty when none was claimed
   */
  public Optional<Long> claimedUserId() {
    return Optional.ofNullable(claimedUserId);
  }

  /**
   * @return whether finishing cleared the other UI admins' certificates
   */
  public boolean cleared() {
    return cleared;
  }

  /**
   * @return the users whose certificates were cleared
   */
  public List<Long> clearedUserIds() {
    return clearedUserIds;
  }

  /**
   * @return the client that finished the run, empty before
   */
  public Optional<String> clientAddress() {
    return Optional.ofNullable(clientAddress);
  }

  @Override
  public String toString() {
    return "RecoveryRun{id=" + id + ", finishedAt=" + finishedAt + "}";
  }
}
