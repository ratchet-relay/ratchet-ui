package com.ratchetrelay.ui.event;

import com.ratchetrelay.ui.model.acl.Rights;
import java.util.Objects;

/**
 * Published (a Spring application event) when a user's stored proof of admin on {@code *} for a
 * cluster flipped (an {@code ACL_LIST} as the user said otherwise than the stored proof), or was
 * renewed after it lapsed ({@code admin.proof-hours}), after the new proof is stored: whether the
 * user is a UI admin is worked out again, and a loss of it kept for the banner.
 */
public final class AdminProofChangedEvent {

  private final long userId;
  private final Rights rights;

  /**
   * @param userId the user
   * @param rights the read that flipped or renewed the proof
   */
  public AdminProofChangedEvent(long userId, Rights rights) {
    this.userId = userId;
    this.rights = Objects.requireNonNull(rights, "rights");
  }

  /**
   * @return the user
   */
  public long userId() {
    return userId;
  }

  /**
   * @return the cluster
   */
  public long clusterId() {
    return rights.clusterId();
  }

  /**
   * @return whether the user is now proven admin on {@code *} there
   */
  public boolean admin() {
    return rights.admin();
  }

  /**
   * @return the read that flipped or renewed the proof
   */
  public Rights rights() {
    return rights;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof AdminProofChangedEvent e && e.userId == userId && e.rights.equals(rights);
  }

  @Override
  public int hashCode() {
    return Long.hashCode(userId) * 31 + rights.hashCode();
  }

  @Override
  public String toString() {
    return "AdminProofChangedEvent{user "
        + userId
        + ", cluster "
        + clusterId()
        + ", "
        + admin()
        + "}";
  }
}
