package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.store.UserRepository;
import com.ratchetrelay.ui.user.AppUser;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The current session. Sign-out is {@code POST /api/session/logout} (Spring Security's logout filter). */
@RestController
@RequestMapping("/api/session")
public class SessionController {

    private final UserRepository users;
    private final LoginMethods loginMethods;

    SessionController(UserRepository users, LoginMethods loginMethods) {
        this.users = users;
        this.loginMethods = loginMethods;
    }

    /** Who is signed in; 401 when nobody is (a setup session alone included). */
    @GetMapping
    ResponseEntity<?> session(Authentication authentication) {
        Optional<AppUser> user = SessionUser.of(authentication).flatMap(u -> users.find(u.id()));
        if (user.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "not signed in"));
        }
        return ResponseEntity.ok(SessionResponse.of(user.get(), Sessions.hasSetup(authentication), users,
            loginMethods));
    }
}
