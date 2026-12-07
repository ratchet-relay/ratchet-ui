package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.UiAdminService;
import com.ratchetrelay.ui.service.UserService;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Keeps a signed-in session in step with its user, at each request: a user disabled or gone, or a
 * session version raised since the sign-in (a password reset or change), ends the session (the
 * request goes on signed out); otherwise the session gets the authorities of the user as it is now:
 * its state, whether it must confirm its e-mail address (local accounts need one), whether it must
 * change its password (an admin set it), and whether {@link UiAdminService} names it; a setup
 * session keeps its setup authority only while setup is not finished. Part of the security filter
 * chain, not a bean.
 */
public final class SessionUserFilter extends OncePerRequestFilter {

    private final UserService users;
    private final UiAdminService admins;
    private final SecurityContextRepository contexts;
    private final SetupService setup;

    public SessionUserFilter(
            UserService users,
            UiAdminService admins,
            SecurityContextRepository contexts,
            SetupService setup) {
        this.users = users;
        this.admins = admins;
        this.contexts = contexts;
        this.setup = setup;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        Optional<SessionUser> signedIn = SessionUser.of(current);

        if (signedIn.isPresent()) {
            Optional<AppUser> user = users.find(signedIn.get().id());

            if (user.isEmpty()
                    || user.get().state() == UserState.DISABLED
                    || user.get().sessionVersion() != signedIn.get().version()) {
                SecurityContextHolder.clearContext();
                HttpSession session = request.getSession(false);

                if (session != null) {
                    session.invalidate();
                }
            } else {
                boolean inSetup = Sessions.hasSetup(current) && !setup.isDone();
                long id = user.get().id();
                boolean active = user.get().state() == UserState.ACTIVE;
                boolean mustConfirm = users.mustConfirmEmail(id);
                boolean mustChange = active && !mustConfirm && users.mustChangePassword(id);
                boolean admin = active && !mustConfirm && !mustChange && admins.isAdmin(id);
                List<GrantedAuthority> expected =
                        Sessions.authorities(
                                user.get().state(), mustConfirm, mustChange, admin, inSetup);

                if (!names(expected).equals(names(current.getAuthorities()))) {
                    Sessions.save(
                            UsernamePasswordAuthenticationToken.authenticated(
                                    signedIn.get(), null, expected),
                            request,
                            response,
                            contexts);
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
