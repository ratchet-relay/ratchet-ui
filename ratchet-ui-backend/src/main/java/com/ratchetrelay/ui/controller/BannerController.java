package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.banner.BannerListResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.banner.AdminLostBanner;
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
 * UI admins only, a lost UI admin to others only). No cluster call; the browser polls it. {@code
 * POST /api/banners/recovery/{id}/dismiss}: a UI admin dismisses a recovery run's banner (204; 404
 * for an unknown run). {@code POST /api/banners/admin-lost/dismiss}: a user dismisses their dropped
 * UI admin's banner (204). None is audited.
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
      description =
          "A lost UI admin (others only), recovery runs (UI admins only) and the issuers'"
              + " intermediates; polled.")
  @ApiResponse(responseCode = "200", description = "The banners.")
  BannerListResponse banners() {
    long userId = userId();
    boolean admin =
        Sessions.has(SecurityContextHolder.getContext().getAuthentication(), Authorities.ADMIN);
    List<AdminLostBanner> lost = admin ? List.of() : banners.adminLostBanners(userId);
    List<RecoveryBanner> runs = admin ? banners.recoveryBanners(userId) : List.of();
    return BannerListResponse.of(lost, runs, banners.banners(userId, admin));
  }

  @PostMapping("/api/banners/recovery/{id}/dismiss")
  @Operation(summary = "Dismiss a recovery run's banner (UI admins)")
  @ApiResponse(responseCode = "204", description = "Dismissed (also when already dismissed).")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such run.")
  ResponseEntity<Void> dismissRecovery(@PathVariable long id) {
    banners.dismissRecovery(id, userId());
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/api/banners/admin-lost/dismiss")
  @Operation(summary = "Dismiss the banner of a dropped UI admin")
  @ApiResponse(responseCode = "204", description = "Dismissed (also when there was none).")
  ResponseEntity<Void> dismissAdminLost() {
    banners.dismissAdminLost(userId());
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
