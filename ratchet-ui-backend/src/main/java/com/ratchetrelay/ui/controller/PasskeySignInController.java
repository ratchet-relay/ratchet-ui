package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.auth.SessionResponse;
import com.ratchetrelay.ui.dto.unlock.PasskeyCredentialRequest;
import com.ratchetrelay.ui.dto.unlock.PasskeyOptionsResponse;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.unlock.Passkey;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.security.PasskeyCeremony;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.security.SignInGate;
import com.ratchetrelay.ui.service.EmailAddressService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.SignInService;
import com.ratchetrelay.ui.service.UiAdminService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/**
 * Passkey sign-in (U3a), when the installer turned the {@code passkey} login method on: one
 * ceremony signs in, and with the PRF output also unlocks the new session. Open; the same setup
 * rule as every method (during setup only the setup session signs in, as the first user).
 */
@RestController
@RequestMapping("/api/auth/passkey")
public class PasskeySignInController {

    private final LoginMethodService loginMethods;
    private final SignInGate gate;
    private final UnlockMethodService unlockMethods;
    private final SignInService signIns;
    private final UserRepository users;
    private final UiAdminService admins;
    private final EmailAddressService addresses;
    private final SecurityContextRepository contexts;
    private final JsonMapper json;

    PasskeySignInController(
            LoginMethodService loginMethods,
            SignInGate gate,
            UnlockMethodService unlockMethods,
            SignInService signIns,
            UserRepository users,
            UiAdminService admins,
            EmailAddressService addresses,
            SecurityContextRepository contexts,
            JsonMapper json) {
        this.loginMethods = loginMethods;
        this.gate = gate;
        this.unlockMethods = unlockMethods;
        this.signIns = signIns;
        this.users = users;
        this.admins = admins;
        this.addresses = addresses;
        this.contexts = contexts;
        this.json = json;
    }

    /**
     * Request options for any discoverable passkey, with the PRF extension. 403 {@code method-off}.
     */
    @PostMapping("/options")
    PasskeyOptionsResponse options(Authentication current, HttpServletRequest request) {
        gate.mode(current, LoginMethod.PASSKEY_SLUG);
        requireOn();
        PasskeyCeremony c = unlockMethods.signInOptions();
        request.getSession().setAttribute(c.attribute(), c);
        return new PasskeyOptionsResponse(json.readTree(c.json()));
    }

    /**
     * Signs in with a passkey: 200 with the session (and {@code unlock}); 401 {@code
     * wrong-credentials}, 429 {@code limited}, 403 {@code disabled}, {@code method-off}, {@code
     * setup}.
     */
    @PostMapping
    SessionResponse signIn(
            @RequestBody PasskeyCredentialRequest body,
            Authentication current,
            HttpServletRequest request,
            HttpServletResponse response) {
        gate.mode(current, LoginMethod.PASSKEY_SLUG);
        requireOn();
        PasskeyCeremony c = UnlockController.take(PasskeyCeremony.Kind.SIGN_IN, request);
        byte[] prf = UnlockController.prf(body.prf());
        String client = request.getRemoteAddr();
        Passkey passkey = unlockMethods.signIn(c, UnlockController.credential(body), client);
        AppUser user = signIns.passkey(passkey.userId(), passkey.id(), client);
        Sessions.signIn(user, request, response, contexts);
        String session = request.getSession().getId();

        if (user.state() == UserState.ACTIVE) {
            unlockMethods.unlockAtSignIn(passkey, session, prf, client);
        }

        return SessionResponse.of(
                user,
                current,
                users,
                loginMethods,
                admins,
                addresses.pending(user.id()).orElse(null),
                unlockMethods.state(user.id(), session));
    }

    private void requireOn() {
        if (loginMethods.find(LoginMethod.PASSKEY_SLUG).filter(LoginMethod::enabled).isEmpty()) {
            throw new SignInRefusedException(
                    SignInRefusedException.Reason.METHOD_OFF, "passkey sign-in is off");
        }
    }
}
