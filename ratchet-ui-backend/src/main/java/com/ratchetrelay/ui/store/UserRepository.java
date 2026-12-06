package com.ratchetrelay.ui.store;

import com.ratchetrelay.ui.user.AppUser;
import com.ratchetrelay.ui.user.LocalCredential;
import com.ratchetrelay.ui.user.UserLogin;
import com.ratchetrelay.ui.user.UserState;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The {@code app_user}, {@code user_login} and {@code local_credential} tables. E-mail addresses and
 * user names come in their stored form (lower case). Writes that break a unique rule (a second user with
 * the same verified e-mail, a login or user name taken) throw Spring's {@code DuplicateKeyException}.
 */
public interface UserRepository {

    /**
     * Whether any user exists (wizard step 8 is done).
     *
     * @return true when one does; false before the database exists
     */
    boolean any();

    /**
     * One user.
     *
     * @param id the id
     * @return the user
     */
    Optional<AppUser> find(long id);

    /**
     * The user a login leads to.
     *
     * @param provider the identity's namespace
     * @param subject  the provider's id of the user
     * @return the user
     */
    Optional<AppUser> findByLogin(String provider, String subject);

    /**
     * The user holding a verified e-mail.
     *
     * @param email the address, stored form
     * @return the user
     */
    Optional<AppUser> findByVerifiedEmail(String email);

    /**
     * A local account's credential.
     *
     * @param userName the user name, stored form
     * @return the credential
     */
    Optional<LocalCredential> findCredential(String userName);

    /**
     * A user's local user name.
     *
     * @param userId the user
     * @return the user name, empty when the user has no local account
     */
    Optional<String> localUserName(long userId);

    /**
     * A user's logins at OIDC providers and GitHub, oldest first.
     *
     * @param userId the user
     * @return the logins
     */
    List<UserLogin> logins(long userId);

    /**
     * Makes a user.
     *
     * @param displayName   the name shown
     * @param email         the e-mail, stored form, or null
     * @param emailVerified whether it is verified
     * @param state         the state
     * @param at            now
     * @return the user
     */
    AppUser create(String displayName, String email, boolean emailVerified, UserState state, Instant at);

    /**
     * Adds a login to a user.
     *
     * @param userId   the user
     * @param method   the login method's slug
     * @param provider the identity's namespace
     * @param subject  the provider's id of the user
     * @param at       now
     */
    void addLogin(long userId, String method, String provider, String subject, Instant at);

    /**
     * Adds a local account to a user.
     *
     * @param userId       the user
     * @param userName     the user name, stored form
     * @param passwordHash the hash
     * @param at           now
     */
    void addCredential(long userId, String userName, String passwordHash, Instant at);

    /**
     * Replaces a password hash (a rehash at sign-in, or a new password).
     *
     * @param userId       the user
     * @param passwordHash the hash
     * @param at           now
     */
    void setPasswordHash(long userId, String passwordHash, Instant at);

    /**
     * Updates what the provider says about a user.
     *
     * @param id            the user
     * @param displayName   the name shown
     * @param email         the e-mail, stored form, or null
     * @param emailVerified whether it is verified
     */
    void updateProfile(long id, String displayName, String email, boolean emailVerified);

    /**
     * Records a sign-in.
     *
     * @param id the user
     * @param at now
     */
    void signedIn(long id, Instant at);

    /**
     * Records a login's use.
     *
     * @param provider the identity's namespace
     * @param subject  the provider's id of the user
     * @param at       now
     */
    void loginUsed(String provider, String subject, Instant at);
}
