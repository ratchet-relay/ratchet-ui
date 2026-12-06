package com.ratchetrelay.ui.dto.banner;

import com.ratchetrelay.ui.model.banner.Banner;
import java.time.Instant;

/**
 * One banner.
 *
 * @param kind {@code issuer-expiring} or {@code issuer-expired}
 * @param clusterId the cluster
 * @param cluster its name
 * @param notAfter the end of its intermediate
 * @param daysLeft whole days left, 0 on the last day and once ended
 * @param waitingKey whether a new key and CSR already wait for the operator
 * @param canAct whether the reader can rekey and upload
 */
public record BannerResponse(
        String kind,
        long clusterId,
        String cluster,
        Instant notAfter,
        long daysLeft,
        boolean waitingKey,
        boolean canAct) {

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
                b.canAct());
    }
}
