package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.recovery.RecoveryFinishRequest;
import com.ratchetrelay.ui.dto.recovery.RecoverySummaryResponse;
import com.ratchetrelay.ui.dto.recovery.RecoveryTokenRequest;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.recovery.RecoveryTokenCheck;
import com.ratchetrelay.ui.security.Authorities;
import com.ratchetrelay.ui.security.RecoverySession;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.RecoveryService;
import com.ratchetrelay.ui.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Recovery ({@code u6.md}): whether it runs (open to anyone), the recovery token opening a recovery
 * session, the summary and finishing (a recovery session, or the recovery account's). Errors: wrong
 * token 401 {@code invalid}; too many 429 {@code limited}; recovery not running 409 {@code
 * not-recovering}; clearing the admins without a recovery account holding a current proof of admin
 * on {@code *} 409 {@code state}.
 */
@RestController
@RequestMapping("/api/recovery")
@Tag(name = "Recovery", description = "Recovery mode: the token, the summary and finishing.")
public class RecoveryController {

  private final RecoveryService recovery;
  private final UserService users;
  private final LoginMethodService loginMethods;
  private final SecurityContextRepository contexts;

  RecoveryController(
      RecoveryService recovery,
      UserService users,
      LoginMethodService loginMethods,
      SecurityContextRepository contexts) {
    this.recovery = recovery;
    this.users = users;
    this.loginMethods = loginMethods;
    this.contexts = contexts;
  }

  /** Whether recovery runs; the summary for a recovery session. */
  @GetMapping
  @Operation(
      summary = "Whether recovery runs",
      description =
          "Open; a recovery session also gets the summary (admins, login methods,"
              + " registration, pending and disabled users, the claimed account).")
  @ApiResponse(responseCode = "200", description = "Running or not, and the summary.")
  RecoverySummaryResponse status() {
    Authentication current = SecurityContextHolder.getContext().getAuthentication();

    if (!recovery.isRunning() || !Sessions.has(current, Authorities.RECOVERY)) {
      return RecoverySummaryResponse.running(recovery.isRunning());
    }

    return RecoverySummaryResponse.of(recovery.summary(), users, loginMethods);
  }

  /** The token from the log opens a recovery session (signed in as nobody). */
  @PostMapping("/session")
  @Operation(
      summary = "Open a recovery session with the token from the log",
      description =
          "The session is signed in as nobody; a sign-in from it claims the recovery" + " account.")
  @ApiResponse(responseCode = "204", description = "The recovery session is open.")
  @ApiResponse(responseCode = "401", description = "`invalid`: the token is wrong.")
  @ApiResponse(responseCode = "409", description = "`not-recovering`: recovery is not running.")
  @ApiResponse(responseCode = "429", description = "`limited`: too many wrong tokens.")
  ResponseEntity<?> openSession(
      @RequestBody RecoveryTokenRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    RecoveryTokenCheck check = recovery.checkToken(body.token(), request.getRemoteAddr());
    Optional<Long> run = recovery.runId();

    if (check == RecoveryTokenCheck.ACCEPTED && run.isPresent()) {
      request.getSession(true);
      request.changeSessionId();
      SecurityContext context = SecurityContextHolder.createEmptyContext();
      context.setAuthentication(
          UsernamePasswordAuthenticationToken.authenticated(
              new RecoverySession(run.get()),
              null,
              List.of(new SimpleGrantedAuthority(Authorities.RECOVERY))));
      SecurityContextHolder.setContext(context);
      contexts.saveContext(context, request, response);
      return ResponseEntity.noContent().build();
    }

    return switch (check) {
      case REFUSED -> wrongToken();
      case LIMITED ->
          throw new RefusedException(
              RefusedException.Reason.LIMITED, "too many wrong recovery tokens; wait a minute");
      default -> throw notRecovering();
    };
  }

  /**
   * Finishes recovery: the app serves normally at once, and every recovery session ends at its next
   * request. The recovery account's session, when it is the caller, stays signed in as a normal
   * session.
   */
  @PostMapping("/finish")
  @Operation(
      summary = "Finish recovery",
      description =
          "The app serves normally at once; recovery sessions end. With `clearAdmins`"
              + " (or the setting), every other user's admin certificates are removed.")
  @ApiResponse(responseCode = "204", description = "Finished.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`not-recovering`; `state`: clearing needs the recovery account's admin" + " proof.")
  ResponseEntity<Void> finish(
      @RequestBody(required = false) RecoveryFinishRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    recovery.finish(body == null ? null : body.clearAdmins(), request.getRemoteAddr());

    if (Sessions.leaveRecovery(request, response, contexts)) {
      return ResponseEntity.noContent().build();
    }

    SecurityContextHolder.clearContext();
    HttpSession session = request.getSession(false);

    if (session != null) {
      session.invalidate();
    }

    return ResponseEntity.noContent().build();
  }

  private static ResponseEntity<ProblemDetail> wrongToken() {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.UNAUTHORIZED, "the recovery token is wrong; it is in the server log");
    problem.setProperty("reason", RefusedException.Reason.INVALID.id());
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem);
  }

  private static RefusedException notRecovering() {
    return new RefusedException(
        RefusedException.Reason.NOT_RECOVERING, "recovery is not running on this instance");
  }
}
