package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.store.UserRepository;
import com.ratchetrelay.ui.user.AppUser;
import com.ratchetrelay.ui.user.EmailAddresses;
import com.ratchetrelay.ui.user.SignIns;
import com.ratchetrelay.ui.user.UnlockMethods;
import com.ratchetrelay.ui.user.UserSessionsEnded;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The current session. Sign-out is {@code POST /api/session/logout} (Spring Security's logout
 * filter); the user's own audit events are {@code GET /api/session/audit} ({@code
 * AuditController}).
 */
@RestController
@RequestMapping("/api/session")
public class SessionController {

    private final UserRepository users;
    private final LoginMethods loginMethods;
    private final SignIns signIns;
    private final UiAdmins admins;
    private final EmailAddresses addresses;
    private final SecurityContextRepository contexts;
    private final UnlockMethods unlockMethods;
    private final ApplicationEventPublisher events;

    SessionController(
            UserRepository users,
            LoginMethods loginMethods,
            SignIns signIns,
            UiAdmins admins,
            EmailAddresses addresses,
            SecurityContextRepository contexts,
            UnlockMethods unlockMethods,
            ApplicationEventPublisher events) {
        this.unlockMethods = unlockMethods;
        this.events = events;
        this.addresses = addresses;
        this.contexts = contexts;
        this.users = users;
        this.loginMethods = loginMethods;
        this.signIns = signIns;
        this.admins = admins;
    }

    /** Who is signed in; 401 when nobody is (a setup session alone included). */
    @GetMapping
    ResponseEntity<?> session(Authentication authentication, HttpServletRequest request) {
        Optional<AppUser> user = SessionUser.of(authentication).flatMap(u -> users.find(u.id()));

        if (user.isEmpty()) {
            return notSignedIn();
        }

        return ResponseEntity.ok(
                SessionResponse.of(
                        user.get(),
                        authentication,
                        users,
                        loginMethods,
                        admins,
                        addresses.pending(user.get().id()).orElse(null),
                        unlockMethods.state(user.get().id(), request.getSession().getId())));
    }

    /**
     * Changes the signed-in user's local password: 204; 401 {@code wrong-credentials} for a wrong
     * current password, 429 when limited (the sign-in limits), 409 {@code no-local-account}, 400
     * for the rules. Clears "must change" (an admin set the password); the session gets its full
     * rights at the next request. The user's other sessions end; this one stays.
     */
    @PutMapping("/password")
    ResponseEntity<?> changePassword(
            @RequestBody PasswordChangeRequest body,
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        Optional<SessionUser> user = SessionUser.of(authentication);

        if (user.isEmpty()) {
            return notSignedIn();
        }

        signIns.changePassword(
                user.get().id(),
                body.currentPassword(),
                body.newPassword(),
                request.getRemoteAddr());
        users.find(user.get().id()).ifPresent(u -> Sessions.keep(u, request, response, contexts));
        events.publishEvent(new UserSessionsEnded(user.get().id(), request.getSession().getId()));
        return ResponseEntity.noContent().build();
    }

    /**
     * A local user asks for another e-mail address: 202 with the address waiting; a link goes to
     * it, and the confirmed address stays until it is used. 401 {@code wrong-credentials}, 429
     * {@code limited} (the sign-in limits), 409 {@code not-available} (mail off), {@code
     * no-local-account}, {@code email-taken}, 400 {@code invalid}.
     */
    @PutMapping("/email")
    ResponseEntity<?> changeEmail(
            @RequestBody EmailChangeRequest body,
            Authentication authentication,
            HttpServletRequest request) {
        Optional<SessionUser> user = SessionUser.of(authentication);

        if (user.isEmpty()) {
            return notSignedIn();
        }

        String pending =
                addresses.change(
                        user.get().id(),
                        body.email(),
                        body.currentPassword(),
                        request.getRemoteAddr());
        return ResponseEntity.accepted().body(new PendingEmailResponse(pending));
    }

    private static ResponseEntity<ProblemDetail> notSignedIn() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "not signed in"));
    }

    /** {@code PUT /api/session/email} input. */
    record EmailChangeRequest(String email, String currentPassword) {

        @Override
        public String toString() {
            return "EmailChangeRequest{email=" + email + ", currentPassword=(hidden)}";
        }
    }

    /** {@code PUT /api/session/email} output: the address waiting for its link. */
    record PendingEmailResponse(String pendingEmail) {}

    /** {@code PUT /api/session/password} input. */
    record PasswordChangeRequest(String currentPassword, String newPassword) {

        @Override
        public String toString() {
            return "PasswordChangeRequest{(hidden)}";
        }
    }
}
