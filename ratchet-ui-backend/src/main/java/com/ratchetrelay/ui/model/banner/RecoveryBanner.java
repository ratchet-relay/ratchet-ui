package com.ratchetrelay.ui.model.banner;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * A recovery run every UI admin but its recovery account sees until they dismiss it ({@link
 * BannerKind#RECOVERY_RUN}): when it ran, who claimed it, and whether it cleared the admins. A run
 * that ended without finishing (a restart) has no end: a claim and settings changes may still have
 * happened.
 */
public final class RecoveryBanner {

  private final long runId;
  private final Instant startedAt;
  private final Instant finishedAt;
  private final String claimedBy;
  private final boolean cleared;
  private final int clearedCount;

  /**
   * @param runId the run
   * @param startedAt when it started
   * @param finishedAt when it finished, null when it ended without finishing
   * @param claimedBy the recovery account's name, null when none was claimed
   * @param cleared whether finishing cleared the other UI admins' certificates
   * @param clearedCount how many users' certificates it cleared
   */
  public RecoveryBanner(
      long runId,
      Instant startedAt,
      Instant finishedAt,
      String claimedBy,
      boolean cleared,
      int clearedCount) {
    this.runId = runId;
    this.startedAt = Objects.requireNonNull(startedAt, "startedAt");
    this.finishedAt = finishedAt;
    this.claimedBy = claimedBy;
    this.cleared = cleared;
    this.clearedCount = clearedCount;
  }

  /**
   * @return what it tells
   */
  public BannerKind kind() {
    return BannerKind.RECOVERY_RUN;
  }

  /**
   * @return the run
   */
  public long runId() {
    return runId;
  }

  /**
   * @return when it started
   */
  public Instant startedAt() {
    return startedAt;
  }

  /**
   * @return when it finished, empty when it ended without finishing
   */
  public Optional<Instant> finishedAt() {
    return Optional.ofNullable(finishedAt);
  }

  /**
   * @return the recovery account's name, empty when none was claimed
   */
  public Optional<String> claimedBy() {
    return Optional.ofNullable(claimedBy);
  }

  /**
   * @return whether finishing cleared the other UI admins' certificates
   */
  public boolean cleared() {
    return cleared;
  }

  /**
   * @return how many users' certificates it cleared
   */
  public int clearedCount() {
    return clearedCount;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof RecoveryBanner b
        && b.runId == runId
        && b.startedAt.equals(startedAt)
        && Objects.equals(b.finishedAt, finishedAt)
        && Objects.equals(b.claimedBy, claimedBy)
        && b.cleared == cleared
        && b.clearedCount == clearedCount;
  }

  @Override
  public int hashCode() {
    return Objects.hash(runId, startedAt, finishedAt, claimedBy, cleared, clearedCount);
  }

  @Override
  public String toString() {
    return "RecoveryBanner{run " + runId + ", finishedAt=" + finishedAt + "}";
  }
}
