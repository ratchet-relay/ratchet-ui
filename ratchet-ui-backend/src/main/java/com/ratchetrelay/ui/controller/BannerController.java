package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.banner.BannerListResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.banner.RecoveryBanner;
import com.ratchetrelay.ui.security.Authorities;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.BannerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/banners}: the banners every page shows, for any signed-in user (recovery runs to
 * UI admins only). No cluster call; the browser polls it. {@code POST
 * /api/banners/recovery/{id}/dismiss}: a UI admin dismisses a recovery run's banner (204; 404 for
 * an unknown run). Neither is audited.
 */
@RestController
@Tag(name = "Banners", description = "The banners every page shows.")
public class BannerController {

  private final BannerService banners;

  BannerController(BannerService banners) {
    this.banners = banners;
  }

  @GetMapping("/api/banners")
  @Operation(
      summary = "The banners to show",
      description = "Recovery runs (UI admins only) and the issuers' intermediates; polled.")
  @ApiResponse(responseCode = "200", description = "The banners.")
  BannerListResponse banners() {
    long userId = userId();
    boolean admin =
        Sessions.has(SecurityContextHolder.getContext().getAuthentication(), Authorities.ADMIN);
    List<RecoveryBanner> runs = admin ? banners.recoveryBanners(userId) : List.of();
    return BannerListResponse.of(runs, banners.banners(userId, admin));
  }

  @PostMapping("/api/banners/recovery/{id}/dismiss")
  @Operation(summary = "Dismiss a recovery run's banner (UI admins)")
  @ApiResponse(responseCode = "204", description = "Dismissed (also when already dismissed).")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such run.")
  ResponseEntity<Void> dismissRecovery(@PathVariable long id) {
    banners.dismissRecovery(id, userId());
    return ResponseEntity.noContent().build();
  }

  private static long userId() {
    return SessionUser.current()
        .orElseThrow(() ->
            new RefusedException(
                RefusedException.Reason.NOT_SIGNED_IN, "a signed-in user is needed"))
        .id();
  }
}
