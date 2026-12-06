package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.cluster.MeResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.RightsService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/clusters/{id}/me}: the signed-in user's rights on a cluster. Not audited (a
 * view).
 */
@RestController
public class MeController {

    private final RightsService rights;

    MeController(RightsService rights) {
        this.rights = rights;
    }

    @GetMapping("/api/clusters/{id}/me")
    MeResponse me(
            @PathVariable long id,
            @RequestParam(defaultValue = "false") boolean refresh,
            HttpServletRequest request) {
        long userId =
                SessionUser.current()
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.STATE,
                                        "a signed-in user is needed"))
                        .id();
        return MeResponse.of(
                rights.meForBrowser(userId, request.getSession().getId(), id, refresh));
    }
}
