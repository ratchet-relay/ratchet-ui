package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.banner.Banner;
import com.ratchetrelay.ui.model.banner.RecoveryBanner;
import java.util.List;

/**
 * The banners every page shows ({@code GET /api/banners}, u5.md section 8). Reads the database
 * only, never a cluster, so the browser can poll it.
 */
public interface BannerService {

  /**
   * The banners for a signed-in user: each cluster whose intermediate CA ends within {@code
   * issuer.banner-days} or has ended, to the users with a certificate there and to every UI admin
   * (and to the creator of a pending cluster).
   *
   * @param userId the user
   * @param admin whether the user is a UI admin
   * @return the banners, soonest end first
   */
  List<Banner> banners(long userId, boolean admin);

  /**
   * The recovery runs a UI admin has not dismissed: every run that ended (finished, or ended
   * without finishing at a restart) but those the user claimed. The caller asks only for UI admins.
   *
   * @param userId the user, a UI admin
   * @return the banners, oldest run first
   */
  List<RecoveryBanner> recoveryBanners(long userId);

  /**
   * Dismisses a recovery run's banner for a user; again is fine. Not audited ({@code recovery_seen}
   * keeps who and when).
   *
   * @param runId the run
   * @param userId the user
   * @throws RefusedException NOT_FOUND for an unknown run
   */
  void dismissRecovery(long runId, long userId);
}
