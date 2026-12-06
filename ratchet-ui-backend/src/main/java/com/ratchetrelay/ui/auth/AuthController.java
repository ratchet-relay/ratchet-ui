package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.mail.Mailer;
import com.ratchetrelay.ui.setup.SetupService;
import com.ratchetrelay.ui.store.UserRepository;
import com.ratchetrelay.ui.user.AppUser;
import com.ratchetrelay.ui.user.EmailAddresses;
import com.ratchetrelay.ui.user.PasswordResets;
import com.ratchetrelay.ui.user.RegistrationMode;
import com.ratchetrelay.ui.user.RegistrationSettings;
import com.ratchetrelay.ui.user.SignInMode;
import com.ratchetrelay.ui.user.SignInRefusedException;
import com.ratchetrelay.ui.user.SignIns;
import com.ratchetrelay.ui.user.UnlockMethods;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
 * Signing in: the methods for the sign-in page, and local accounts (sign-in, registration, address
 * confirmation, password reset by mail). OIDC and GitHub sign in through {@code
 * /oauth2/authorization/<slug>} (Spring Security).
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
    private final EmailAddresses addresses;
    private final PasswordResets resets;
    private final Mailer mailer;
    private final UnlockMethods unlockMethods;

    AuthController(
            LoginMethods loginMethods,
            RegistrationSettings registration,
            SetupService setup,
            SignIns signIns,
            SignInGate gate,
            UserRepository users,
            SecurityContextRepository contexts,
            UiAdmins admins,
            EmailAddresses addresses,
            PasswordResets resets,
            Mailer mailer,
            UnlockMethods unlockMethods) {
        this.unlockMethods = unlockMethods;
        this.addresses = addresses;
        this.resets = resets;
        this.mailer = mailer;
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
        boolean passkey = false;

        for (LoginMethod m : loginMethods.list()) {
            if (!m.enabled()) {
                continue;
            }

            boolean isLocal = m.kind() == LoginMethodKind.LOCAL;
            boolean isPasskey = m.kind() == LoginMethodKind.PASSKEY;
            local |= isLocal;
            passkey |= isPasskey;
            out.add(
                    new MethodView(
                            m.slug(),
                            m.kind().id(),
                            m.displayName(),
                            isLocal || isPasskey ? null : "/oauth2/authorization/" + m.slug()));
        }

        boolean mail = mailer.isOn();
        return new MethodsResponse(
                out,
                local,
                local && setup.isDone(),
                registration.current().mode().map(RegistrationMode::id).orElse(null),
                local && mail && setup.isDone(),
                local && mail,
                passkey);
    }

    /**
     * Local sign-in. 401 for a wrong user name or password (the same for both), 429 when limited.
     */
    @PostMapping("/login")
    SessionResponse login(
            @RequestBody LoginRequest body,
            Authentication current,
            HttpServletRequest request,
            HttpServletResponse response) {
        gate.mode(current, LoginMethod.LOCAL_SLUG);
        requireLocal();
        AppUser user = signIns.local(body.userName(), body.password(), request.getRemoteAddr());
        Sessions.signIn(user, request, response, contexts);
        return SessionResponse.of(
                user,
                current,
                users,
                loginMethods,
                admins,
                addresses.pending(user.id()).orElse(null),
                unlockMethods.state(user.id(), request.getSession().getId()));
    }

    /**
     * Local registration, once setup is finished (the first account is wizard step 9). Signs in.
     */
    @PostMapping("/register")
    ResponseEntity<SessionResponse> register(
            @RequestBody RegisterRequest body,
            Authentication current,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (gate.mode(current, LoginMethod.LOCAL_SLUG) != SignInMode.NORMAL) {
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.SETUP,
                    "setup is not finished: make the first account in the setup wizard (step 9)");
        }

        requireLocal();
        Optional<String> email = addresses.forNewAccount(body.email());
        AppUser user =
                signIns.registerLocal(
                        body.userName(), body.password(), body.name(), SignInMode.NORMAL);
        email.ifPresent(e -> addresses.sendConfirmation(user.id(), e));
        Sessions.signIn(user, request, response, contexts);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        SessionResponse.of(
                                user,
                                current,
                                users,
                                loginMethods,
                                admins,
                                addresses.pending(user.id()).orElse(null),
                                unlockMethods.state(user.id(), request.getSession().getId())));
    }

    /**
     * Confirms an address through the link's token (open: the link may be opened signed out). 204;
     * 400 {@code token-invalid}; 409 {@code email-taken}; 429 after five bad links a minute.
     */
    @PostMapping("/email/confirm")
    ResponseEntity<Void> confirmEmail(@RequestBody TokenRequest body, HttpServletRequest request) {
        addresses.confirm(body.token(), request.getRemoteAddr());
        return ResponseEntity.noContent().build();
    }

    /**
     * Asks for a password reset link. Always 202 and no body, whether or not a mail goes out; 409
     * {@code not-available} while mail is off; 429 when this client asked too often.
     */
    @PostMapping("/password-reset")
    ResponseEntity<Void> passwordReset(@RequestBody ResetRequest body, HttpServletRequest request) {
        resets.request(body.email(), request.getRemoteAddr());
        return ResponseEntity.accepted().build();
    }

    /**
     * Sets a new password through the link's token; every session of the user ends; no sign-in.
     * 204; 400 {@code token-invalid} or {@code invalid} (the password rules); 429 after five bad
     * links a minute.
     */
    @PostMapping("/password-reset/confirm")
    ResponseEntity<Void> passwordResetConfirm(
            @RequestBody ResetConfirmRequest body, HttpServletRequest request) {
        resets.confirm(body.token(), body.newPassword(), request.getRemoteAddr());
        return ResponseEntity.noContent().build();
    }

    private void requireLocal() {
        if (loginMethods.find(LoginMethod.LOCAL_SLUG).filter(LoginMethod::enabled).isEmpty()) {
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.METHOD_OFF, "local accounts are off");
        }
    }

    /**
     * The sign-in page's methods. {@code registration}: open or approval, null before setup step 6.
     * {@code passwordReset}: local accounts can reset their password by mail. {@code
     * emailRequired}: a local account must give an e-mail address (mail is on). {@code
     * passkeySignIn}: passkeys sign in (U3a).
     */
    record MethodsResponse(
            List<MethodView> methods,
            boolean localSignIn,
            boolean localRegistration,
            String registration,
            boolean passwordReset,
            boolean emailRequired,
            boolean passkeySignIn) {}

    /** {@code POST /api/auth/email/confirm} input. */
    record TokenRequest(String token) {

        @Override
        public String toString() {
            return "TokenRequest{(hidden)}";
        }
    }

    /** {@code POST /api/auth/password-reset} input. */
    record ResetRequest(String email) {}

    /** {@code POST /api/auth/password-reset/confirm} input. */
    record ResetConfirmRequest(String token, String newPassword) {

        @Override
        public String toString() {
            return "ResetConfirmRequest{(hidden)}";
        }
    }

    /** A method; {@code signInUrl} is where the browser goes (null for local accounts). */
    record MethodView(String slug, String kind, String name, String signInUrl) {}

    /** Local sign-in input. */
    record LoginRequest(String userName, String password) {

        @Override
        public String toString() {
            return "LoginRequest{userName=" + userName + ", password=(hidden)}";
        }
    }

    /**
     * Local registration input; {@code name} is the name shown, the user name when left out; {@code
     * email} needed while mail is on (a confirmation link goes to it), refused while it is off.
     */
    record RegisterRequest(String userName, String password, String name, String email) {

        @Override
        public String toString() {
            return "RegisterRequest{userName=" + userName + ", password=(hidden)}";
        }
    }
}
