package com.ratchetrelay.ui.dto.recovery;

import com.ratchetrelay.ui.model.recovery.RecoverySummary;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A UI admin in the recovery summary: a user whose certificate holds {@code admin} on {@code *} on
 * at least one cluster. Times are ISO-8601 in UTC.
 *
 * @param userId the user
 * @param name its name
 * @param state {@code pending}, {@code active} or {@code disabled}
 * @param clusters the clusters where its certificate holds the right
 */
public record RecoveryAdminResponse(
    long userId, String name, String state, List<ClusterBody> clusters) {

  /**
   * One cluster.
   *
   * @param clusterId the cluster
   * @param name its name
   * @param provedAt when the right was last proved, null when never
   */
  public record ClusterBody(long clusterId, String name, @Nullable String provedAt) {}

  /**
   * @param admin the admin
   * @return the response
   */
  public static RecoveryAdminResponse of(RecoverySummary.Admin admin) {
    List<ClusterBody> clusters = new ArrayList<>();

    for (RecoverySummary.AdminCluster c : admin.clusters()) {
      String provedAt = c.provedAt().map(Instant::toString).orElse(null);
      clusters.add(new ClusterBody(c.clusterId(), c.clusterName(), provedAt));
    }

    return new RecoveryAdminResponse(
        admin.userId(), admin.displayName(), admin.state().id(), clusters);
  }
}
