package com.ratchetrelay.ui.dto.banner;

import com.ratchetrelay.ui.model.banner.Banner;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code GET /api/banners}: what every page shows.
 *
 * @param banners the banners, soonest end first
 */
public record BannerListResponse(List<BannerResponse> banners) {

    /**
     * @param banners the banners
     * @return the response
     */
    public static BannerListResponse of(List<Banner> banners) {
        List<BannerResponse> out = new ArrayList<>();

        for (Banner b : banners) {
            out.add(BannerResponse.of(b));
        }

        return new BannerListResponse(out);
    }
}
