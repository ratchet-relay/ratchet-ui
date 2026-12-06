package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.pending.PendingActionsResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.security.Authorities;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.PendingService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/pending}: the pending indicator, for any signed-in user. No cluster call; the
 * browser polls it. Not audited (a view).
 */
@RestController
public class PendingController {

    private final PendingService pending;

    PendingController(PendingService pending) {
        this.pending = pending;
    }

    @GetMapping("/api/pending")
    PendingActionsResponse pending(HttpServletRequest request) {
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
        return PendingActionsResponse.of(
                pending.pending(userId, request.getSession().getId(), admin));
    }
}
