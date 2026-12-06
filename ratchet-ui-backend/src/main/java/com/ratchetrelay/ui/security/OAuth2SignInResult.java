package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.context.SecurityContextRepository;

/**
 * How an OIDC or GitHub sign-in ends. Success: the session keeps a {@link SessionUser} (not the
 * provider's tokens or claims) and the browser goes to {@code /}. Refused by the rules: {@code
 * /?signin=refused&reason=...} (already audited). Any other failure (the provider refused, a bad ID
 * token, an unknown method): {@code /?signin=failed}, audited with the OAuth2 error code only.
 */
public final class OAuth2SignInResult
        implements AuthenticationSuccessHandler, AuthenticationFailureHandler {

    private static final Pattern METHOD =
            Pattern.compile("^/(?:login/oauth2/code|oauth2/authorization)/([a-z0-9-]{1,40})$");
    private static final int MAX_CODE = 100;

    private final SecurityContextRepository contexts;
    private final AuditService audit;

    public OAuth2SignInResult(SecurityContextRepository contexts, AuditService audit) {
        this.contexts = contexts;
        this.audit = audit;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException {
        if (!(authentication.getPrincipal() instanceof SignedIn signedIn)) {
            throw new IllegalStateException("an OAuth2 sign-in ended without a user");
        }

        Sessions.save(signedIn.session(), request, response, contexts);
        response.sendRedirect(request.getContextPath() + "/");
    }

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception)
            throws IOException {
        SignInRefusedException refused = refusal(exception);

        if (refused != null) {
            response.sendRedirect(
                    request.getContextPath() + "/?signin=refused&reason=" + refused.reason().id());
            return;
        }

        String code =
                exception instanceof OAuth2AuthenticationException o
                        ? o.getError().getErrorCode()
                        : exception.getClass().getSimpleName();
        audit.record(
                AuditEvent.builder("auth.sign-in", AuditOutcome.FAILED)
                        .target(method(request))
                        .error(code.length() > MAX_CODE ? code.substring(0, MAX_CODE) : code)
                        .build());
        response.sendRedirect(request.getContextPath() + "/?signin=failed");
    }

    private static SignInRefusedException refusal(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SignInRefusedException r) {
                return r;
            }
        }

        return null;
    }

    private static String method(HttpServletRequest request) {
        Matcher m =
                METHOD.matcher(
                        request.getRequestURI().substring(request.getContextPath().length()));
        return m.matches() ? m.group(1) : null;
    }
}
