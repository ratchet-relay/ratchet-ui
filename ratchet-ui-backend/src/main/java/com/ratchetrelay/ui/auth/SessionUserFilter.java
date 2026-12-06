package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.store.UserRepository;
import com.ratchetrelay.ui.user.AppUser;
import com.ratchetrelay.ui.user.UserState;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Keeps a signed-in session in step with its user, at each request: a user disabled or gone ends the
 * session (the request goes on signed out); a user approved or set back to pending gets the authorities
 * of its new state. Part of the security filter chain, not a bean.
 */
final class SessionUserFilter extends OncePerRequestFilter {

    private final UserRepository users;
    private final SecurityContextRepository contexts;

    SessionUserFilter(UserRepository users, SecurityContextRepository contexts) {
        this.users = users;
        this.contexts = contexts;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        Optional<SessionUser> signedIn = SessionUser.of(current);
        if (signedIn.isPresent()) {
            Optional<AppUser> user = users.find(signedIn.get().id());
            if (user.isEmpty() || user.get().state() == UserState.DISABLED) {
                SecurityContextHolder.clearContext();
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
            } else {
                boolean setup = Sessions.hasSetup(current);
                List<GrantedAuthority> expected = Sessions.authorities(user.get().state(), setup);
                if (!names(expected).equals(names(current.getAuthorities()))) {
                    Sessions.save(Sessions.authentication(user.get(), setup), request, response, contexts);
                }
            }
        }
        chain.doFilter(request, response);
    }

    private static Set<String> names(Iterable<? extends GrantedAuthority> authorities) {
        Set<String> out = new HashSet<>();
        for (GrantedAuthority a : authorities) {
            out.add(a.getAuthority());
        }
        return out;
    }
}
