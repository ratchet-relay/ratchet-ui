package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.cluster.MeResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.RightsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/clusters/{id}/me}: the signed-in user's rights on a cluster, read from it with
 * the user's certificate (cached per session). Not audited (a view).
 */
@RestController
@Tag(name = "Rights", description = "The user's rights on a cluster, from its ACL rules.")
public class MeController {

  private final RightsService rights;

  MeController(RightsService rights) {
    this.rights = rights;
  }

  @GetMapping("/api/clusters/{id}/me")
  @Operation(summary = "My rights on a cluster")
  @ApiResponse(responseCode = "200", description = "The principal, rules and what it can do.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such cluster.")
  @ApiResponse(responseCode = "409", description = "`noCertificate`, `certificateExpired`.")
  @ClusterCallResponses
  MeResponse me(
      @PathVariable long id,
      @RequestParam(defaultValue = "false") boolean refresh,
      HttpServletRequest request) {
    long userId =
        SessionUser.current()
            .orElseThrow(() ->
                new RefusedException(
                    RefusedException.Reason.NOT_SIGNED_IN, "a signed-in user is needed"))
            .id();
    return MeResponse.of(rights.meForBrowser(userId, request.getSession().getId(), id, refresh));
  }
}
