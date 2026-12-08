package com.ratchetrelay.ui.exception;

import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps the application's exceptions to problem details (RFC 9457). */
@RestControllerAdvice
public class ApiExceptionHandler {

  @ExceptionHandler(SetupException.class)
  ProblemDetail setup(SetupException e) {
    HttpStatus status =
        switch (e.reason()) {
          case INVALID, INVALID_NAME, NOT_SET, INVALID_KEY, INVALID_PORT -> HttpStatus.BAD_REQUEST;
          case OUT_OF_ORDER, ALREADY_DONE, PRESET, CONFIG_FILE_NOT_DEPLOYED -> HttpStatus.CONFLICT;
          case CERTIFICATE_INVALID, KEY_MISMATCH, CERTIFICATE_EXPIRED, NOT_YET_VALID ->
              HttpStatus.UNPROCESSABLE_CONTENT;
        };
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
    problem.setProperty("reason", Problems.reason(e.reason()));
    return problem;
  }

  /** The database step could not open the database: 422 with why (never the password). */
  @ExceptionHandler(DatabaseOpenException.class)
  ProblemDetail databaseOpen(DatabaseOpenException e) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    problem.setProperty("reason", Problems.reason(e.reason()));
    return problem;
  }

  /** A call that needs the database before setup's database step opened it. */
  @ExceptionHandler(DatabaseClosedException.class)
  ProblemDetail databaseClosed(DatabaseClosedException e) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    problem.setProperty("reason", "noDatabase");
    return problem;
  }

  @ExceptionHandler(RefusedException.class)
  ResponseEntity<ProblemDetail> refused(RefusedException e) {
    HttpStatus status =
        switch (e.reason()) {
          case INVALID,
              TOKEN_INVALID,
              CODE_WRONG,
              UNLOCK_FAILED,
              WEBAUTHN_FAILED,
              CERTIFICATE_INVALID,
              KEY_MISMATCH,
              NO_SPIFFE_ID,
              EXPIRED,
              NOT_YET_VALID,
              ISSUER_INVALID,
              ISSUER_KEY_MISMATCH,
              KEY_STORE_UNAVAILABLE,
              CHALLENGE_INVALID,
              SIGNATURE_INVALID,
              UNTRUSTED_CERTIFICATE,
              OUTSIDE_TRUST_DOMAIN ->
              HttpStatus.BAD_REQUEST;
          case NOT_SIGNED_IN -> HttpStatus.UNAUTHORIZED;
          case DENIED -> HttpStatus.FORBIDDEN;
          case STALE_VERSION,
              CONFLICT,
              NODE_HOLDS_MEMBER_LIST,
              GONE_AFTER_CREATE,
              CONFIRM_REDUCTION,
              CERTIFICATE_EXPIRED,
              CLUSTER_PENDING,
              NO_ISSUER,
              ISSUER_EXPIRED,
              IDENTITY_IN_USE,
              NOT_RECOVERING ->
              HttpStatus.CONFLICT;
          case RETRY -> HttpStatus.SERVICE_UNAVAILABLE;
          case SERVER_ERROR -> HttpStatus.BAD_GATEWAY;
          case REJECTED -> HttpStatus.UNPROCESSABLE_CONTENT;
          case NOT_FOUND -> HttpStatus.NOT_FOUND;
          case EXISTS,
              PRESET,
              STATE,
              SELF,
              LAST_METHOD,
              LOCKS_YOU_OUT,
              NO_LOCAL_ACCOUNT,
              EMAIL_TAKEN,
              NOT_AVAILABLE,
              NO_UNLOCK_METHOD,
              LAST_UNLOCK_METHOD,
              NO_CERTIFICATE ->
              HttpStatus.CONFLICT;
          case NOT_ADMIN -> HttpStatus.FORBIDDEN;
          case TLS_REFUSED -> HttpStatus.UNPROCESSABLE_CONTENT;
          case CONNECTION_FAILED -> HttpStatus.BAD_GATEWAY;
          case TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
          case LIMITED -> HttpStatus.TOO_MANY_REQUESTS;
        };
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
    problem.setProperty("reason", e.reason().id());

    for (Map.Entry<String, Object> p : e.properties().entrySet()) {
      problem.setProperty(p.getKey(), p.getValue());
    }

    ResponseEntity.BodyBuilder reply = ResponseEntity.status(status);

    if (e.reason() == RefusedException.Reason.RETRY) {
      reply.header(HttpHeaders.RETRY_AFTER, "1");
    }

    return reply.body(problem);
  }

  /** The session holds no unlocked key: 423, with what the user can unlock with. */
  @ExceptionHandler(LockedException.class)
  ProblemDetail locked(LockedException e) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.LOCKED, e.getMessage());
    problem.setTitle("Locked");
    problem.setProperty("reason", "locked");
    problem.setProperty("unlockWith", e.unlockWith());
    return problem;
  }

  /**
   * An issuer key on a PKCS#11 token cannot be used now: 503, retryable. The cause is logged where
   * it happened; the detail never holds a PIN or a key.
   */
  @ExceptionHandler(IssuerUnavailableException.class)
  ProblemDetail issuerUnavailable(IssuerUnavailableException e) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    problem.setProperty("reason", "issuerUnavailable");
    problem.setProperty("retryable", true);
    return problem;
  }

  /** The SMTP server could not be reached or refused: 502, with its reply (never what was sent). */
  @ExceptionHandler(SmtpFailedException.class)
  ProblemDetail smtpFailed(SmtpFailedException e) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, e.getMessage());
    problem.setProperty("reason", "smtpFailed");
    problem.setProperty("smtpReply", e.reply().orElse(null));
    return problem;
  }

  @ExceptionHandler(SignInRefusedException.class)
  ProblemDetail signInRefused(SignInRefusedException e) {
    HttpStatus status =
        switch (e.reason()) {
          case WRONG_CREDENTIALS -> HttpStatus.UNAUTHORIZED;
          case LIMITED -> HttpStatus.TOO_MANY_REQUESTS;
          case DISABLED, DOMAIN, EMAIL_NOT_VERIFIED, SETUP, METHOD_OFF -> HttpStatus.FORBIDDEN;
          case RECOVERY -> HttpStatus.SERVICE_UNAVAILABLE;
        };
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
    problem.setProperty("reason", e.reason().id());
    return problem;
  }
}
