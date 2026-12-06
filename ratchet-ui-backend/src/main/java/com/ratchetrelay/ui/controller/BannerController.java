package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.banner.BannerListResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.security.Authorities;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.BannerService;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/banners}: the banners every page shows, for any signed-in user. No cluster call;
 * the browser polls it. Not audited (a view).
 */
@RestController
public class BannerController {

    private final BannerService banners;

    BannerController(BannerService banners) {
        this.banners = banners;
    }

    @GetMapping("/api/banners")
    BannerListResponse banners() {
        long userId =
                SessionUser.current()
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.STATE,
                                        "a signed-in user is needed"))
                        .id();
        boolean admin =
                Sessions.has(
                        SecurityContextHolder.getContext().getAuthentication(), Authorities.ADMIN);
        return BannerListResponse.of(banners.banners(userId, admin));
    }
}
