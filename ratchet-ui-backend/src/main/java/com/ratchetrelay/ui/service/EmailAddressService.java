package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.SignInRefusedException;
import java.time.Instant;
import java.util.Optional;

/**
 * The e-mail addresses of local accounts. An address is on an account only once confirmed through a
 * link sent to it; until then it waits in the link's token. A confirmed address counts as verified
 * (no provider's sign-in takes it) but never links a provider's login to the local account. With
 * mail off, local accounts take no address.
 */
public interface EmailAddressService {

    /**
     * Checks the address given with a new local account (registration, the first account): required
     * while mail is on, refused while it is off.
     *
     * @param email the address as typed, or null
     * @return the stored form; empty when none is given and mail is off
     * @throws com.ratchetrelay.ui.exception.RefusedException INVALID, EMAIL_TAKEN
     */
    Optional<String> forNewAccount(String email);

    /**
     * Sends a confirmation link for an address (24 hours; replaces an earlier link).
     *
     * @param userId the user, with a local account
     * @param email the address, stored form
     */
    void sendConfirmation(long userId, String email);

    /**
     * A signed-in local user asks for another address: checks the current password and sends a link
     * to the new address. The confirmed address stays in use until the link is used.
     *
     * @param userId the user
     * @param email the new address as typed
     * @param currentPassword the current password; never kept, logged or audited
     * @param client the client address
     * @return the address waiting, stored form
     * @throws com.ratchetrelay.ui.exception.RefusedException NOT_AVAILABLE, NO_LOCAL_ACCOUNT,
     *     INVALID, EMAIL_TAKEN
     * @throws SignInRefusedException WRONG_CREDENTIALS, LIMITED
     */
    String change(long userId, String email, String currentPassword, String client);

    /**
     * Uses a confirmation link: the address goes on the account, confirmed. A notice goes to the
     * address it replaces.
     *
     * @param token the token from the link
     * @param client the client address
     * @throws com.ratchetrelay.ui.exception.RefusedException TOKEN_INVALID, EMAIL_TAKEN
     * @throws SignInRefusedException LIMITED (five bad tokens a minute per client)
     */
    void confirm(String token, String client);

    /**
     * The address waiting for confirmation.
     *
     * @param userId the user
     * @return the address, empty when none waits
     */
    Optional<String> pending(long userId);

    /**
     * Deletes the links sent by mail (address confirmations and password resets) that stopped
     * working.
     *
     * @param now now
     * @return how many went
     */
    int deleteExpiredLinks(Instant now);
}
