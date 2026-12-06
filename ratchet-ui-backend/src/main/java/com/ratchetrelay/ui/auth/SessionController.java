package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.store.UserRepository;
import com.ratchetrelay.ui.user.AppUser;
import com.ratchetrelay.ui.user.SignIns;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The current session. Sign-out is {@code POST /api/session/logout} (Spring Security's logout filter); the
 * user's own audit events are {@code GET /api/session/audit} ({@code AuditController}).
 */
@RestController
@RequestMapping("/api/session")
public class SessionController {

    private final UserRepository users;
    private final LoginMethods loginMethods;
    private final SignIns signIns;
    private final UiAdmins admins;

    SessionController(UserRepository users, LoginMethods loginMethods, SignIns signIns, UiAdmins admins) {
        this.users = users;
        this.loginMethods = loginMethods;
        this.signIns = signIns;
        this.admins = admins;
    }

    /** Who is signed in; 401 when nobody is (a setup session alone included). */
    @GetMapping
    ResponseEntity<?> session(Authentication authentication) {
        Optional<AppUser> user = SessionUser.of(authentication).flatMap(u -> users.find(u.id()));
        if (user.isEmpty()) {
            return notSignedIn();
        }
        return ResponseEntity.ok(SessionResponse.of(user.get(), authentication, users, loginMethods, admins));
    }

    /**
     * Changes the signed-in user's local password: 204; 401 {@code wrong-credentials} for a wrong current
     * password, 429 when limited (the sign-in limits), 409 {@code no-local-account}, 400 for the rules.
     * Clears "must change" (an admin set the password); the session gets its full rights at the next request.
     */
    @PutMapping("/password")
    ResponseEntity<?> changePassword(@RequestBody PasswordChangeRequest body, Authentication authentication,
                                     HttpServletRequest request) {
        Optional<SessionUser> user = SessionUser.of(authentication);
        if (user.isEmpty()) {
            return notSignedIn();
        }
        signIns.changePassword(user.get().id(), body.currentPassword(), body.newPassword(), request.getRemoteAddr());
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<ProblemDetail> notSignedIn() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
            .body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "not signed in"));
    }

    /** {@code PUT /api/session/password} input. */
    record PasswordChangeRequest(String currentPassword, String newPassword) {

        @Override
        public String toString() {
            return "PasswordChangeRequest{(hidden)}";
        }
    }
}
