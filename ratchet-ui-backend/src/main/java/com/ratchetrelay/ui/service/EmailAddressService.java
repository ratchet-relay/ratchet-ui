package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.SignInRefusedException;
import java.time.Instant;
import java.util.Optional;

/**
 * The e-mail addresses of local accounts. A local account signs in with its address and holds it
 * from registration on; the address is on the account (verified) only once confirmed through a link
 * sent to it. A changed address waits in the link's token, and the account signs in with the old
 * one until the new one is confirmed. A local account's address, confirmed or not, is taken by no
 * provider's sign-in, and never links a provider's login to the local account.
 */
public interface EmailAddressService {

  /**
   * Checks the address a new local account (registration, the first account) signs in with:
   * required, and held by no other account (a local account's address, confirmed or not, or another
   * user's confirmed one).
   *
   * @param email the address as typed, or null
   * @return the stored form
   * @throws com.ratchetrelay.ui.exception.RefusedException INVALID, EMAIL_TAKEN
   */
  String forNewAccount(String email);

  /**
   * Sends a confirmation link for an address (24 hours; replaces an earlier link); nothing while
   * mail is off.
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
   *     INVALID, EMAIL_TAKEN, LIMITED (five confirmation links a day, as {@link #resend})
   * @throws SignInRefusedException WRONG_CREDENTIALS, LIMITED
   */
  String change(long userId, String email, String currentPassword, String client);

  /**
   * Sends the confirmation link again, with a new token (the old link stops working), to the
   * address that waits: the one asked for in a change while its link is valid, else the local
   * account's sign-in address while it is not confirmed. At most once a minute, and five links a
   * day, per user (the registration's link and address changes count too).
   *
   * @param userId the user
   * @return the address the link went to, stored form
   * @throws com.ratchetrelay.ui.exception.RefusedException NOT_AVAILABLE, NOTHING_TO_CONFIRM,
   *     LIMITED
   */
  String resend(long userId);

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

  /**
   * Deletes the local accounts registered more than 7 days ago whose address was never confirmed
   * and that nobody uses: no sign-in since registering, no passkey and no passphrase, and never the
   * first account. Audited as {@code user.delete} on each.
   *
   * @param now now
   * @return how many went
   */
  int deleteUnusedUnconfirmed(Instant now);
}
