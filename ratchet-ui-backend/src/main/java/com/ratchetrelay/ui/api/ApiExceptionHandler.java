package com.ratchetrelay.ui.api;

import com.ratchetrelay.ui.setup.SetupException;
import com.ratchetrelay.ui.user.SignInRefusedException;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps the application's exceptions to problem details (RFC 9457). */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(SetupException.class)
    ProblemDetail setup(SetupException e) {
        HttpStatus status = e.reason() == SetupException.Reason.INVALID ? HttpStatus.BAD_REQUEST : HttpStatus.CONFLICT;
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
        problem.setProperty("reason", e.reason().name().toLowerCase(Locale.ROOT));
        return problem;
    }

    @ExceptionHandler(RefusedException.class)
    ProblemDetail refused(RefusedException e) {
        HttpStatus status = switch (e.reason()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case EXISTS, PRESET, STATE, SELF, LAST_METHOD, NO_LOCAL_ACCOUNT -> HttpStatus.CONFLICT;
        };
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
        problem.setProperty("reason", e.reason().id());
        return problem;
    }

    @ExceptionHandler(SignInRefusedException.class)
    ProblemDetail signInRefused(SignInRefusedException e) {
        HttpStatus status = switch (e.reason()) {
            case WRONG_CREDENTIALS -> HttpStatus.UNAUTHORIZED;
            case LIMITED -> HttpStatus.TOO_MANY_REQUESTS;
            case DISABLED, DOMAIN, EMAIL_NOT_VERIFIED, SETUP, METHOD_OFF -> HttpStatus.FORBIDDEN;
        };
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
        problem.setProperty("reason", e.reason().id());
        return problem;
    }
}
