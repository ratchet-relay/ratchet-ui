package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.SignInRefusedException;

/**
 * Password reset by mail, for local accounts with a confirmed address. Asking always gets the same
 * answer, whether or not a mail goes out.
 */
public interface PasswordResetService {

    /**
     * Sends a reset link (30 minutes, single use; replaces an earlier one) when the address is the
     * confirmed address of an active local account. Otherwise nothing, with the same answer. Five
     * requests a minute per client, then LIMITED; three mails an hour per address, then silently
     * none.
     *
     * @param email the address as typed
     * @param client the client address
     * @throws com.ratchetrelay.ui.exception.RefusedException NOT_AVAILABLE (mail off), INVALID (not
     *     an address)
     * @throws SignInRefusedException LIMITED
     */
    void request(String email, String client);

    /**
     * Uses a reset link: sets the new password, clears "must change", ends every session of the
     * user, and sends a notice. Does not sign in.
     *
     * @param token the token from the link
     * @param newPassword the new password; never kept, logged or audited
     * @param client the client address
     * @throws com.ratchetrelay.ui.exception.RefusedException TOKEN_INVALID, INVALID (the password
     *     rules; the link still works)
     * @throws SignInRefusedException LIMITED (five bad tokens a minute per client)
     */
    void confirm(String token, String newPassword, String client);
}
