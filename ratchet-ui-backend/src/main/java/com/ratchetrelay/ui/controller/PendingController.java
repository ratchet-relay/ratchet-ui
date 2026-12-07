package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.pending.PendingActionsResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.security.Authorities;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.PendingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/pending}: the pending indicator, for any signed-in user. No cluster call; the
 * browser polls it. Not audited (a view).
 */
@RestController
@Tag(name = "Pending", description = "The pending indicator: what waits for the user.")
public class PendingController {

  private final PendingService pending;

  PendingController(PendingService pending) {
    this.pending = pending;
  }

  @GetMapping("/api/pending")
  @Operation(
      summary = "What waits for the user",
      description = "Registrations to approve for UI admins; polled by the browser.")
  @ApiResponse(responseCode = "200", description = "The pending actions.")
  PendingActionsResponse pending(HttpServletRequest request) {
    long userId =
        SessionUser.current()
            .orElseThrow(() ->
                new RefusedException(
                    RefusedException.Reason.NOT_SIGNED_IN, "a signed-in user is needed"))
            .id();
    boolean admin =
        Sessions.has(SecurityContextHolder.getContext().getAuthentication(), Authorities.ADMIN);
    return PendingActionsResponse.of(pending.pending(userId, request.getSession().getId(), admin));
  }
}
