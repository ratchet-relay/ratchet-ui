package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.auth.SessionResponse;
import com.ratchetrelay.ui.dto.user.EmailChangeRequest;
import com.ratchetrelay.ui.dto.user.PasswordChangeRequest;
import com.ratchetrelay.ui.dto.user.PendingEmailResponse;
import com.ratchetrelay.ui.event.UserSessionsEndedEvent;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.EmailAddressService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.SignInService;
import com.ratchetrelay.ui.service.UiAdminService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import com.ratchetrelay.ui.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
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
import org.springframework.web.bind.annotation.PostMapping;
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
@Tag(name = "Session", description = "The signed-in user's session, password and e-mail address.")
public class SessionController {

  private final UserService users;
  private final LoginMethodService loginMethods;
  private final SignInService signIns;
  private final UiAdminService admins;
  private final SetupService setup;
  private final EmailAddressService addresses;
  private final SecurityContextRepository contexts;
  private final UnlockMethodService unlockMethods;
  private final ApplicationEventPublisher events;

  SessionController(
      UserService users,
      LoginMethodService loginMethods,
      SignInService signIns,
      UiAdminService admins,
      SetupService setup,
      EmailAddressService addresses,
      SecurityContextRepository contexts,
      UnlockMethodService unlockMethods,
      ApplicationEventPublisher events) {
    this.unlockMethods = unlockMethods;
    this.events = events;
    this.addresses = addresses;
    this.contexts = contexts;
    this.users = users;
    this.loginMethods = loginMethods;
    this.signIns = signIns;
    this.admins = admins;
    this.setup = setup;
  }

  /** Who is signed in; 401 when nobody is (a setup session alone included). */
  @GetMapping
  @Operation(summary = "Who is signed in")
  @ApiResponse(
      responseCode = "200",
      description = "The user, their sign-in methods, admin flag and unlock state.",
      content = @Content(schema = @Schema(implementation = SessionResponse.class)))
  @ApiResponse(responseCode = "401", description = "Nobody is signed in (a setup session alone).")
  ResponseEntity<?> session(Authentication authentication, HttpServletRequest request) {
    Optional<AppUser> user = SessionUser.of(authentication).flatMap(u -> users.find(u.id()));

    if (user.isEmpty()) {
      return notSignedIn();
    }

    return ResponseEntity.ok(
        SessionResponse.of(
            users.account(user.get()),
            authentication,
            loginMethods,
            admins,
            setup,
            addresses.pending(user.get().id()).orElse(null),
            unlockMethods.state(user.get().id(), request.getSession().getId())));
  }

  /**
   * Changes the signed-in user's local password: 204; 401 {@code wrongCredentials} for a wrong
   * current password, 429 when limited (the sign-in limits), 409 {@code noLocalAccount}, 400 for
   * the rules. Clears "must change" (an admin set the password); the session gets its full rights
   * at the next request. The user's other sessions end; this one stays.
   */
  @PutMapping("/password")
  @Operation(
      summary = "Change the own local password",
      description = "Clears \"must change\"; the user's other sessions end, this one stays.")
  @ApiResponse(responseCode = "204", description = "Changed.")
  @ApiResponse(responseCode = "400", description = "The new password breaks the rules.")
  @ApiResponse(responseCode = "401", description = "`wrongCredentials`: the current password.")
  @ApiResponse(responseCode = "409", description = "`noLocalAccount`.")
  @ApiResponse(responseCode = "429", description = "`limited`: the sign-in limits.")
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
        user.get().id(), body.currentPassword(), body.newPassword(), request.getRemoteAddr());
    users.find(user.get().id()).ifPresent(u -> Sessions.keep(u, request, response, contexts));
    events.publishEvent(new UserSessionsEndedEvent(user.get().id(), request.getSession().getId()));
    return ResponseEntity.noContent().build();
  }

  /**
   * A local user asks for another e-mail address: 202 with the address waiting; a link goes to it,
   * and the confirmed address stays until it is used. 401 {@code wrongCredentials}, 429 {@code
   * limited} (the sign-in limits, or five confirmation links a day), 409 {@code notAvailable} (mail
   * off), {@code noLocalAccount}, {@code emailTaken}, 400 {@code invalid}.
   */
  @PutMapping("/email")
  @Operation(
      summary = "Ask for another e-mail address (local accounts)",
      description = "A link goes to the new address; the confirmed one stays until it is used.")
  @ApiResponse(
      responseCode = "202",
      description = "The address waiting for its link.",
      content = @Content(schema = @Schema(implementation = PendingEmailResponse.class)))
  @ApiResponse(responseCode = "400", description = "`invalid`.")
  @ApiResponse(responseCode = "401", description = "`wrongCredentials`.")
  @ApiResponse(
      responseCode = "409",
      description = "`notAvailable` (mail off), `noLocalAccount`, `emailTaken`.")
  @ApiResponse(
      responseCode = "429",
      description = "`limited`: the sign-in limits; five confirmation links a day.")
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
            user.get().id(), body.email(), body.currentPassword(), request.getRemoteAddr());
    return ResponseEntity.accepted().body(new PendingEmailResponse(pending));
  }

  /**
   * Sends the confirmation link again to the address that waits (a change asked for, or a local
   * account's unconfirmed sign-in address): 202 with that address; the old link stops working. 409
   * {@code nothingToConfirm}, {@code notAvailable} (mail off); 429 {@code limited} (once a minute,
   * five links a day).
   */
  @PostMapping("/email/resend")
  @Operation(
      summary = "Send the confirmation link again",
      description = "To the address waiting for its link; the link sent before stops working.")
  @ApiResponse(
      responseCode = "202",
      description = "The address the link went to.",
      content = @Content(schema = @Schema(implementation = PendingEmailResponse.class)))
  @ApiResponse(responseCode = "409", description = "`nothingToConfirm`, `notAvailable` (mail off).")
  @ApiResponse(
      responseCode = "429",
      description = "`limited`: once a minute, five links a day (address changes count).")
  ResponseEntity<?> resendEmail(Authentication authentication) {
    Optional<SessionUser> user = SessionUser.of(authentication);

    if (user.isEmpty()) {
      return notSignedIn();
    }

    return ResponseEntity.accepted()
        .body(new PendingEmailResponse(addresses.resend(user.get().id())));
  }

  private static ResponseEntity<ProblemDetail> notSignedIn() {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "not signed in");
    problem.setProperty("reason", RefusedException.Reason.NOT_SIGNED_IN.id());
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem);
  }
}
