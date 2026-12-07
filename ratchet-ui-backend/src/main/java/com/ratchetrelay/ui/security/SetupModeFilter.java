package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.exception.Problems;
import com.ratchetrelay.ui.service.SetupService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * While setup is not finished, every {@code /api} path but {@code /api/setup}, {@code /api/auth}
 * and {@code /api/session} (signing in, for the first account) answers 503. Once the first account
 * is claimed, {@code /api/setup/**} (all but {@code GET /api/setup} and {@code POST
 * /api/setup/session}) needs a setup session signed in as it: anyone else gets 403 with reason
 * {@code first-account}. The app's static files are served, so the browser can show the wizard.
 * Part of the security filter chain, after {@link SessionUserFilter}, not a bean (a bean would also
 * be registered as a plain servlet filter).
 */
public final class SetupModeFilter extends OncePerRequestFilter {

    private final SetupService setup;

    /**
     * @param setup the setup service
     */
    public SetupModeFilter(SetupService setup) {
        this.setup = setup;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean api = path.equals("/api") || path.startsWith("/api/");
        boolean open =
                under(path, "/api/setup")
                        || under(path, "/api/auth")
                        || under(path, "/api/session");

        if (api && !open && !setup.isDone()) {
            Problems.write(response, HttpStatus.SERVICE_UNAVAILABLE, "setup is not finished");
            return;
        }

        if (under(path, "/api/setup") && !alwaysOpen(path, request.getMethod())) {
            Optional<Long> first = setup.isDone() ? Optional.empty() : setup.firstUserId();

            if (first.isPresent() && !firstAccountSession(first.get())) {
                Problems.write(
                        response,
                        HttpStatus.FORBIDDEN,
                        "the first account exists: sign in as it in a setup session",
                        "first-account");
                return;
            }
        }

        chain.doFilter(request, response);
    }

    /** {@code GET /api/setup} and {@code POST /api/setup/session}: open to anyone, always. */
    private static boolean alwaysOpen(String path, String method) {
        return (path.equals("/api/setup") && "GET".equals(method))
                || (path.equals("/api/setup/session") && "POST".equals(method));
    }

    private static boolean firstAccountSession(long firstUserId) {
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        return Sessions.hasSetup(current)
                && SessionUser.of(current).map(u -> u.id() == firstUserId).orElse(false);
    }

    private static boolean under(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }
}
