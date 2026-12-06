package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.model.banner.Banner;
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
}
