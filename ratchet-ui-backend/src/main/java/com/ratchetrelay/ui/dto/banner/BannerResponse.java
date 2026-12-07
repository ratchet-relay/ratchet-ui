package com.ratchetrelay.ui.dto.banner;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ratchetrelay.ui.model.banner.Banner;
import com.ratchetrelay.ui.model.banner.RecoveryBanner;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * One banner. A cluster's intermediate ({@code issuerExpiring}, {@code issuerExpired}) has the
 * cluster fields; a recovery run ({@code recoveryRun}) has the run fields. Fields of the other kind
 * are left out, and so is {@code finishedAt} of a run that ended without finishing, and {@code
 * claimedBy} of a run nobody claimed.
 *
 * @param kind {@code issuerExpiring}, {@code issuerExpired} or {@code recoveryRun}
 * @param clusterId the cluster
 * @param cluster its name
 * @param notAfter the end of its intermediate
 * @param daysLeft whole days left, 0 on the last day and once ended
 * @param waitingKey whether a new key and CSR already wait for the operator
 * @param canAct whether the reader can rekey and upload
 * @param runId the recovery run (dismissed through {@code POST
 *     /api/banners/recovery/{runId}/dismiss})
 * @param startedAt when it started
 * @param finishedAt when it finished
 * @param claimedBy the recovery account's name
 * @param cleared whether finishing cleared the other UI admins' certificates
 * @param clearedCount how many users' certificates it cleared
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BannerResponse(
    String kind,
    @Nullable Long clusterId,
    @Nullable String cluster,
    @Nullable Instant notAfter,
    @Nullable Long daysLeft,
    @Nullable Boolean waitingKey,
    @Nullable Boolean canAct,
    @Nullable Long runId,
    @Nullable Instant startedAt,
    @Nullable Instant finishedAt,
    @Nullable String claimedBy,
    @Nullable Boolean cleared,
    @Nullable Integer clearedCount) {

  /**
   * @param b the banner
   * @return the response
   */
  public static BannerResponse of(Banner b) {
    return new BannerResponse(
        b.kind().id(),
        b.clusterId(),
        b.clusterName(),
        b.notAfter(),
        b.daysLeft(),
        b.waitingKey(),
        b.canAct(),
        null,
        null,
        null,
        null,
        null,
        null);
  }

  /**
   * @param b the recovery run's banner
   * @return the response
   */
  public static BannerResponse of(RecoveryBanner b) {
    return new BannerResponse(
        b.kind().id(),
        null,
        null,
        null,
        null,
        null,
        null,
        b.runId(),
        b.startedAt(),
        b.finishedAt().orElse(null),
        b.claimedBy().orElse(null),
        b.cleared(),
        b.clearedCount());
  }
}
