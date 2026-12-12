package com.ratchetrelay.ui.dto.banner;

import com.ratchetrelay.ui.model.banner.AdminLostBanner;
import com.ratchetrelay.ui.model.banner.Banner;
import com.ratchetrelay.ui.model.banner.RecoveryBanner;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code GET /api/banners}: what every page shows.
 *
 * @param banners the banners: a lost UI admin first (dropped, then stale), then recovery runs
 *     (oldest first), then intermediates (soonest end first)
 */
public record BannerListResponse(List<BannerResponse> banners) {

  /**
   * @param adminLost the lost UI admin's banners
   * @param recoveryRuns the recovery runs' banners
   * @param banners the intermediates' banners
   * @return the response
   */
  public static BannerListResponse of(
      List<AdminLostBanner> adminLost, List<RecoveryBanner> recoveryRuns, List<Banner> banners) {
    List<BannerResponse> out = new ArrayList<>();

    for (AdminLostBanner b : adminLost) {
      out.add(BannerResponse.of(b));
    }

    for (RecoveryBanner b : recoveryRuns) {
      out.add(BannerResponse.of(b));
    }

    for (Banner b : banners) {
      out.add(BannerResponse.of(b));
    }

    return new BannerListResponse(out);
  }
}
