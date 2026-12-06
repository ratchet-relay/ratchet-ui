package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.exception.PasskeyException;
import com.ratchetrelay.ui.model.unlock.Passkey;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * The WebAuthn relying party: options for the browser, and checks of what it answers. The relying
 * party id is the public URL's host, the allowed origin its origin. Every ceremony asks for user
 * verification (a passkey's PRF output differs with and without it) and sends the PRF extension
 * with the install's salt.
 */
public interface PasskeyRelyingParty {

    /**
     * Options to create a passkey.
     *
     * @param userId the user; their WebAuthn user handle is made on first use
     * @param name the account name the authenticator shows (e-mail or user name)
     * @param displayName the name it shows
     * @param existing the user's passkeys (excluded: no second passkey on one authenticator)
     * @param label the label the new passkey will get
     * @return the ceremony
     */
    PasskeyCeremony creation(
            long userId, String name, String displayName, List<Passkey> existing, String label);

    /**
     * Options to use a passkey, with the PRF extension.
     *
     * @param kind what for: {@code ENROLL_PRF}, {@code UNLOCK} or {@code SIGN_IN}
     * @param allow the passkeys allowed; empty for any (a sign-in: discoverable passkeys)
     * @param passkeyId the passkey of an enrollment's PRF ceremony, or null
     * @return the ceremony
     */
    PasskeyCeremony request(PasskeyCeremony.Kind kind, List<Passkey> allow, Long passkeyId);

    /**
     * Checks a new passkey and stores it as pending.
     *
     * @param creation the ceremony it answers
     * @param credential what {@code create()} gave, as JSON (any PRF result in it is dropped
     *     unread)
     * @return the passkey, pending
     * @throws PasskeyException when it does not check out
     */
    Passkey register(PasskeyCeremony creation, JsonNode credential);

    /**
     * Checks an assertion and records the use.
     *
     * @param request the ceremony it answers
     * @param credential what {@code get()} gave, as JSON (any PRF result in it is dropped unread)
     * @return the passkey used, any state
     * @throws PasskeyException when it does not check out
     */
    Passkey verify(PasskeyCeremony request, JsonNode credential);

    /**
     * The install's PRF salt (made at first use).
     *
     * @return 32 bytes
     */
    byte[] prfSalt();
}
