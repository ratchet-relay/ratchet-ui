package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.setup.SetupService;
import com.ratchetrelay.ui.store.UserRepository;
import com.ratchetrelay.ui.user.AppUser;
import com.ratchetrelay.ui.user.RegistrationMode;
import com.ratchetrelay.ui.user.RegistrationSettings;
import com.ratchetrelay.ui.user.SignInMode;
import com.ratchetrelay.ui.user.SignInRefusedException;
import com.ratchetrelay.ui.user.SignIns;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Signing in: the methods for the sign-in page, and local accounts (sign-in and registration). OIDC and
 * GitHub sign in through {@code /oauth2/authorization/<slug>} (Spring Security).
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final LoginMethods loginMethods;
    private final RegistrationSettings registration;
    private final SetupService setup;
    private final SignIns signIns;
    private final SignInGate gate;
    private final UserRepository users;
    private final SecurityContextRepository contexts;
    private final UiAdmins admins;

    AuthController(LoginMethods loginMethods, RegistrationSettings registration, SetupService setup, SignIns signIns,
                   SignInGate gate, UserRepository users, SecurityContextRepository contexts, UiAdmins admins) {
        this.admins = admins;
        this.loginMethods = loginMethods;
        this.registration = registration;
        this.setup = setup;
        this.signIns = signIns;
        this.gate = gate;
        this.users = users;
        this.contexts = contexts;
    }

    /** The enabled methods, and whether local sign-in and registration are on. Open to anyone. */
    @GetMapping("/methods")
    MethodsResponse methods() {
        List<MethodView> out = new ArrayList<>();
        boolean local = false;
        for (LoginMethod m : loginMethods.list()) {
            if (!m.enabled()) {
                continue;
            }
            boolean isLocal = m.kind() == LoginMethodKind.LOCAL;
            local |= isLocal;
            out.add(new MethodView(m.slug(), m.kind().id(), m.displayName(),
                isLocal ? null : "/oauth2/authorization/" + m.slug()));
        }
        return new MethodsResponse(out, local, local && setup.isDone(),
            registration.current().mode().map(RegistrationMode::id).orElse(null));
    }

    /** Local sign-in. 401 for a wrong user name or password (the same for both), 429 when limited. */
    @PostMapping("/login")
    SessionResponse login(@RequestBody LoginRequest body, Authentication current, HttpServletRequest request,
                          HttpServletResponse response) {
        gate.mode(current, LoginMethod.LOCAL_SLUG);
        requireLocal();
        AppUser user = signIns.local(body.userName(), body.password(), request.getRemoteAddr());
        Sessions.signIn(user, request, response, contexts);
        return SessionResponse.of(user, current, users, loginMethods, admins);
    }

    /** Local registration, once setup is finished (the first account is wizard step 8). Signs in. */
    @PostMapping("/register")
    ResponseEntity<SessionResponse> register(@RequestBody RegisterRequest body, Authentication current,
                                             HttpServletRequest request, HttpServletResponse response) {
        if (gate.mode(current, LoginMethod.LOCAL_SLUG) != SignInMode.NORMAL) {
            throw new SignInRefusedException(SignInRefusedException.Reason.SETUP,
                "setup is not finished: make the first account in the setup wizard (step 8)");
        }
        requireLocal();
        AppUser user = signIns.registerLocal(body.userName(), body.password(), body.name(), SignInMode.NORMAL);
        Sessions.signIn(user, request, response, contexts);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(SessionResponse.of(user, current, users, loginMethods, admins));
    }

    private void requireLocal() {
        if (loginMethods.find(LoginMethod.LOCAL_SLUG).filter(LoginMethod::enabled).isEmpty()) {
            throw new SignInRefusedException(SignInRefusedException.Reason.METHOD_OFF, "local accounts are off");
        }
    }

    /** The sign-in page's methods. {@code registration}: open or approval, null before setup step 6. */
    record MethodsResponse(List<MethodView> methods, boolean localSignIn, boolean localRegistration,
                           String registration) {
    }

    /** A method; {@code signInUrl} is where the browser goes (null for local accounts). */
    record MethodView(String slug, String kind, String name, String signInUrl) {
    }

    /** Local sign-in input. */
    record LoginRequest(String userName, String password) {

        @Override
        public String toString() {
            return "LoginRequest{userName=" + userName + ", password=(hidden)}";
        }
    }

    /** Local registration input; {@code name} is the name shown, the user name when left out. */
    record RegisterRequest(String userName, String password, String name) {

        @Override
        public String toString() {
            return "RegisterRequest{userName=" + userName + ", password=(hidden)}";
        }
    }
}
