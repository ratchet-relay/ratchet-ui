package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.exception.Problems;
import com.ratchetrelay.ui.service.SetupService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * While setup is not finished, every {@code /api} path but {@code /api/setup}, {@code /api/auth}
 * and {@code /api/session} (signing in, for step 9) answers 503. The app's static files are served,
 * so the browser can show the wizard. Part of the security filter chain, not a bean (a bean would
 * also be registered as a plain servlet filter).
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

        chain.doFilter(request, response);
    }

    private static boolean under(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }
}
