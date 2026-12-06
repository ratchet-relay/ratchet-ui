package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.store.UserRepository;
import com.ratchetrelay.ui.user.AppUser;
import com.ratchetrelay.ui.user.EmailAddresses;
import com.ratchetrelay.ui.user.Passkey;
import com.ratchetrelay.ui.user.PasskeyCeremony;
import com.ratchetrelay.ui.user.SignInRefusedException;
import com.ratchetrelay.ui.user.SignIns;
import com.ratchetrelay.ui.user.UnlockMethods;
import com.ratchetrelay.ui.user.UserState;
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

    private final LoginMethods loginMethods;
    private final SignInGate gate;
    private final UnlockMethods unlockMethods;
    private final SignIns signIns;
    private final UserRepository users;
    private final UiAdmins admins;
    private final EmailAddresses addresses;
    private final SecurityContextRepository contexts;
    private final JsonMapper json;

    PasskeySignInController(
            LoginMethods loginMethods,
            SignInGate gate,
            UnlockMethods unlockMethods,
            SignIns signIns,
            UserRepository users,
            UiAdmins admins,
            EmailAddresses addresses,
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
    UnlockController.OptionsResponse options(Authentication current, HttpServletRequest request) {
        gate.mode(current, LoginMethod.PASSKEY_SLUG);
        requireOn();
        PasskeyCeremony c = unlockMethods.signInOptions();
        request.getSession().setAttribute(c.attribute(), c);
        return new UnlockController.OptionsResponse(json.readTree(c.json()));
    }

    /**
     * Signs in with a passkey: 200 with the session (and {@code unlock}); 401 {@code
     * wrong-credentials}, 429 {@code limited}, 403 {@code disabled}, {@code method-off}, {@code
     * setup}.
     */
    @PostMapping
    SessionResponse signIn(
            @RequestBody UnlockController.CredentialRequest body,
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
