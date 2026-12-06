package com.ratchetrelay.ui.repository;

import com.ratchetrelay.ui.model.user.EmailToken;
import com.ratchetrelay.ui.model.user.EmailTokenPurpose;
import java.time.Instant;
import java.util.Optional;

/** The {@code email_token} table: links sent by mail, by the hash of their token. */
public interface EmailTokenRepository {

    /**
     * Stores a token, after deleting the user's earlier ones of the same purpose (a new link
     * replaces them).
     *
     * @param userId the user
     * @param purpose what it is for
     * @param tokenHash the token's hash
     * @param email the address it goes to
     * @param at now
     * @param expiresAt when it stops working
     */
    void replace(
            long userId,
            EmailTokenPurpose purpose,
            String tokenHash,
            String email,
            Instant at,
            Instant expiresAt);

    /**
     * A token that still works.
     *
     * @param tokenHash the token's hash
     * @param purpose what it must be for
     * @param now now
     * @return the token; empty when unknown, used, expired or for another purpose
     */
    Optional<EmailToken> find(String tokenHash, EmailTokenPurpose purpose, Instant now);

    /**
     * The newest working token of a user for a purpose.
     *
     * @param userId the user
     * @param purpose what it is for
     * @param now now
     * @return the token
     */
    Optional<EmailToken> latest(long userId, EmailTokenPurpose purpose, Instant now);

    /**
     * Uses up a token.
     *
     * @param id the token
     * @return false when another request used it first
     */
    boolean delete(long id);

    /**
     * Deletes a user's tokens of a purpose.
     *
     * @param userId the user
     * @param purpose what they are for
     */
    void deleteAll(long userId, EmailTokenPurpose purpose);

    /**
     * Deletes the tokens that stopped working.
     *
     * @param now now
     * @return how many went
     */
    int deleteExpired(Instant now);
}
