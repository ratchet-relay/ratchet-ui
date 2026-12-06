package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.user.Passkey;
import com.ratchetrelay.ui.user.PasskeyCeremony;
import com.ratchetrelay.ui.user.UnlockMethods;
import com.ratchetrelay.ui.user.UnlockState;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The B unlock of the signed-in user (U3a): passkeys (two ceremonies to enrol: create, then the
 * PRF), the passphrase, unlocking and locking the session. An active user (wizard step 9: the setup
 * session signed in as the first user). A ceremony's options wait in the session and are used once.
 */
@RestController
@RequestMapping("/api/session")
public class UnlockController {

    private final UnlockMethods methods;
    private final JsonMapper json;

    UnlockController(UnlockMethods methods, JsonMapper json) {
        this.methods = methods;
        this.json = json;
    }

    /** The user's enrolled passkeys. */
    @GetMapping("/passkeys")
    List<PasskeyView> passkeys() {
        List<PasskeyView> out = new ArrayList<>();

        for (Passkey p : methods.passkeys(userId())) {
            out.add(PasskeyView.of(p));
        }

        return out;
    }

    /**
     * Enrolment, first ceremony: creation options. 423 when the user has a method and the session
     * is locked.
     */
    @PostMapping("/passkeys/options")
    OptionsResponse enrolOptions(@RequestBody LabelRequest body, HttpServletRequest request) {
        PasskeyCeremony c = methods.enrolOptions(userId(), sessionId(request), body.label());
        return keep(c, request);
    }

    /** Enrolment: the new passkey; answers the PRF ceremony's options and the passkey's id. */
    @PostMapping("/passkeys")
    RegisteredResponse register(@RequestBody CredentialRequest body, HttpServletRequest request) {
        PasskeyCeremony creation = take(PasskeyCeremony.Kind.CREATE, request);
        PasskeyCeremony prf = methods.register(userId(), creation, credential(body));
        OptionsResponse options = keep(prf, request);
        return new RegisteredResponse(prf.passkeyId().orElseThrow(), options.publicKey());
    }

    /**
     * Enrolment, second ceremony: the PRF output wraps the data key; without one the passkey only
     * signs in.
     */
    @PostMapping("/passkeys/{id}/prf")
    ResponseEntity<PasskeyView> finishEnrolment(
            @PathVariable long id,
            @RequestBody CredentialRequest body,
            HttpServletRequest request) {
        PasskeyCeremony c = take(PasskeyCeremony.Kind.ENROL_PRF, request);

        if (c.passkeyId().orElse(-1L) != id) {
            throw new RefusedException(
                    RefusedException.Reason.STATE, "no enrolment of passkey " + id + " waits");
        }

        Passkey p =
                methods.finishEnrolment(
                        userId(),
                        sessionId(request),
                        c,
                        credential(body),
                        prf(body.prf()),
                        request.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED).body(PasskeyView.of(p));
    }

    /** Deletes a passkey. */
    @DeleteMapping("/passkeys/{id}")
    ResponseEntity<Void> deletePasskey(@PathVariable long id) {
        methods.deletePasskey(userId(), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * Sets or replaces the passphrase. 423 when the user has a method and the session is locked.
     */
    @PutMapping("/passphrase")
    ResponseEntity<Void> setPassphrase(
            @RequestBody PassphraseRequest body, HttpServletRequest request) {
        methods.setPassphrase(
                userId(), sessionId(request), chars(body.passphrase()), request.getRemoteAddr());
        return ResponseEntity.noContent().build();
    }

    /** Deletes the passphrase. */
    @DeleteMapping("/passphrase")
    ResponseEntity<Void> deletePassphrase() {
        methods.deletePassphrase(userId());
        return ResponseEntity.noContent().build();
    }

    /** Unlock with a passkey: request options for the user's passkeys that unlock. */
    @PostMapping("/unlock/options")
    OptionsResponse unlockOptions(HttpServletRequest request) {
        return keep(methods.unlockOptions(userId()), request);
    }

    /** Unlocks the session with a passkey (and its PRF output) or the passphrase. */
    @PostMapping("/unlock")
    UnlockResponse unlock(@RequestBody UnlockRequest body, HttpServletRequest request) {
        long user = userId();
        String session = sessionId(request);

        if ("passkey".equals(body.method())) {
            PasskeyCeremony c = take(PasskeyCeremony.Kind.UNLOCK, request);
            methods.unlockWithPasskey(
                    user,
                    session,
                    c,
                    credential(new CredentialRequest(body.credential(), null)),
                    prf(body.prf()),
                    request.getRemoteAddr());
        } else if ("passphrase".equals(body.method())) {
            methods.unlockWithPassphrase(
                    user, session, chars(body.passphrase()), request.getRemoteAddr());
        } else {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "method: passkey or passphrase");
        }

        return UnlockResponse.of(methods.state(user, session));
    }

    /** Locks the session: its data key goes; the user stays signed in. */
    @PostMapping("/lock")
    ResponseEntity<Void> lock(HttpServletRequest request) {
        methods.lock(userId(), sessionId(request));
        return ResponseEntity.noContent().build();
    }

    private OptionsResponse keep(PasskeyCeremony c, HttpServletRequest request) {
        request.getSession().setAttribute(c.attribute(), c);
        return new OptionsResponse(json.readTree(c.json()));
    }

    /**
     * Takes the ceremony of a kind waiting in the session (once).
     *
     * @param kind the kind
     * @param request the request
     * @return the ceremony
     * @throws RefusedException STATE when none waits
     */
    static PasskeyCeremony take(PasskeyCeremony.Kind kind, HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        Object c = session == null ? null : session.getAttribute(PasskeyCeremony.attribute(kind));

        if (session != null) {
            session.removeAttribute(PasskeyCeremony.attribute(kind));
        }

        if (!(c instanceof PasskeyCeremony ceremony)) {
            throw new RefusedException(
                    RefusedException.Reason.STATE,
                    "no passkey ceremony waits: ask for its options first");
        }

        return ceremony;
    }

    /**
     * The PRF output from its base64url form.
     *
     * @param prf base64url, or null
     * @return the bytes, or null
     * @throws RefusedException INVALID when it is not base64url
     */
    static byte[] prf(String prf) {
        if (prf == null || prf.isEmpty()) {
            return null;
        }

        try {
            return Base64.getUrlDecoder().decode(prf);
        } catch (IllegalArgumentException e) {
            throw new RefusedException(RefusedException.Reason.INVALID, "prf: base64url is needed");
        }
    }

    static JsonNode credential(CredentialRequest body) {
        if (body.credential() == null || !body.credential().isObject()) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "credential: a WebAuthn credential is needed");
        }

        return body.credential();
    }

    private static char[] chars(String s) {
        if (s == null) {
            throw new RefusedException(RefusedException.Reason.INVALID, "passphrase: needed");
        }

        return s.toCharArray();
    }

    private static long userId() {
        return SessionUser.current()
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.STATE, "a signed-in user is needed"))
                .id();
    }

    private static String sessionId(HttpServletRequest request) {
        return request.getSession().getId();
    }

    /** WebAuthn options for the browser ({@code navigator.credentials.create/get}, JSON form). */
    record OptionsResponse(JsonNode publicKey) {}

    /** A new passkey, pending, and the options of its PRF ceremony. */
    record RegisteredResponse(long id, JsonNode publicKey) {}

    /** {@code POST /api/session/passkeys/options} input. */
    record LabelRequest(String label) {}

    /**
     * A WebAuthn answer, with the PRF output (base64url of {@code results.first}) in its own field.
     *
     * @param credential the credential as JSON ({@code PublicKeyCredential.toJSON()})
     * @param prf the PRF output, or null
     */
    record CredentialRequest(JsonNode credential, String prf) {

        @Override
        public String toString() {
            return "CredentialRequest{prf=" + (prf == null ? "none" : "(hidden)") + "}";
        }
    }

    /** {@code PUT /api/session/passphrase} input. */
    record PassphraseRequest(String passphrase) {

        @Override
        public String toString() {
            return "PassphraseRequest{passphrase=(hidden)}";
        }
    }

    /**
     * {@code POST /api/session/unlock} input: {@code passkey} with credential and prf, or {@code
     * passphrase}.
     */
    record UnlockRequest(String method, JsonNode credential, String prf, String passphrase) {

        @Override
        public String toString() {
            return "UnlockRequest{method=" + method + ", secrets=(hidden)}";
        }
    }

    /** The session's unlock state. */
    record UnlockResponse(boolean unlocked, int passkeys, boolean passphrase) {

        static UnlockResponse of(UnlockState s) {
            return new UnlockResponse(s.unlocked(), s.passkeys(), s.passphrase());
        }
    }

    /** A passkey as listed; {@code unlocks}: it wraps the data key (else it only signs in). */
    record PasskeyView(
            long id,
            String label,
            Instant createdAt,
            Instant lastUsedAt,
            boolean backupEligible,
            boolean backedUp,
            List<String> transports,
            boolean unlocks) {

        static PasskeyView of(Passkey p) {
            return new PasskeyView(
                    p.id(),
                    p.label(),
                    p.createdAt(),
                    p.lastUsedAt().orElse(null),
                    p.backupEligible(),
                    p.backupState(),
                    List.copyOf(p.transports()),
                    p.unlocks());
        }
    }
}
