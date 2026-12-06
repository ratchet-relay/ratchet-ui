package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.auth.EmailTokenRequest;
import com.ratchetrelay.ui.dto.auth.LoginRequest;
import com.ratchetrelay.ui.dto.auth.PasswordResetConfirmRequest;
import com.ratchetrelay.ui.dto.auth.PasswordResetRequest;
import com.ratchetrelay.ui.dto.auth.RegisterRequest;
import com.ratchetrelay.ui.dto.auth.SessionResponse;
import com.ratchetrelay.ui.dto.auth.SignInMethodResponse;
import com.ratchetrelay.ui.dto.auth.SignInMethodsResponse;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.mail.Mailer;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.security.SignInGate;
import com.ratchetrelay.ui.service.EmailAddressService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.PasswordResetService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.SignInService;
import com.ratchetrelay.ui.service.UiAdminService;
import com.ratchetrelay.ui.service.UnlockMethodService;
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

    private final LoginMethodService loginMethods;
    private final RegistrationSettingService registration;
    private final SetupService setup;
    private final SignInService signIns;
    private final SignInGate gate;
    private final UserRepository users;
    private final SecurityContextRepository contexts;
    private final UiAdminService admins;
    private final EmailAddressService addresses;
    private final PasswordResetService resets;
    private final Mailer mailer;
    private final UnlockMethodService unlockMethods;

    AuthController(
            LoginMethodService loginMethods,
            RegistrationSettingService registration,
            SetupService setup,
            SignInService signIns,
            SignInGate gate,
            UserRepository users,
            SecurityContextRepository contexts,
            UiAdminService admins,
            EmailAddressService addresses,
            PasswordResetService resets,
            Mailer mailer,
            UnlockMethodService unlockMethods) {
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
    SignInMethodsResponse methods() {
        List<SignInMethodResponse> out = new ArrayList<>();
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
                    new SignInMethodResponse(
                            m.slug(),
                            m.kind().id(),
                            m.displayName(),
                            isLocal || isPasskey ? null : "/oauth2/authorization/" + m.slug()));
        }

        boolean mail = mailer.isOn();
        return new SignInMethodsResponse(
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
    ResponseEntity<Void> confirmEmail(
            @RequestBody EmailTokenRequest body, HttpServletRequest request) {
        addresses.confirm(body.token(), request.getRemoteAddr());
        return ResponseEntity.noContent().build();
    }

    /**
     * Asks for a password reset link. Always 202 and no body, whether or not a mail goes out; 409
     * {@code not-available} while mail is off; 429 when this client asked too often.
     */
    @PostMapping("/password-reset")
    ResponseEntity<Void> passwordReset(
            @RequestBody PasswordResetRequest body, HttpServletRequest request) {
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
            @RequestBody PasswordResetConfirmRequest body, HttpServletRequest request) {
        resets.confirm(body.token(), body.newPassword(), request.getRemoteAddr());
        return ResponseEntity.noContent().build();
    }

    private void requireLocal() {
        if (loginMethods.find(LoginMethod.LOCAL_SLUG).filter(LoginMethod::enabled).isEmpty()) {
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.METHOD_OFF, "local accounts are off");
        }
    }
}
