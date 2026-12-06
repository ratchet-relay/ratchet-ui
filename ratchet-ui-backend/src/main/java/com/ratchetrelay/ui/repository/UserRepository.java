package com.ratchetrelay.ui.repository;

import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.LocalCredential;
import com.ratchetrelay.ui.model.user.UserLogin;
import com.ratchetrelay.ui.model.user.UserState;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The {@code app_user}, {@code user_login} and {@code local_credential} tables. E-mail addresses
 * and user names come in their stored form (lower case). Writes that break a unique rule (a second
 * user with the same e-mail, a login or user name taken) throw Spring's {@code
 * DuplicateKeyException}.
 */
public interface UserRepository {

    /**
     * Whether any user exists (wizard step 9 is done).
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
     * @param subject the provider's id of the user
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
     * The user holding an e-mail, verified or not (at most one does).
     *
     * @param email the address, stored form
     * @return the user
     */
    Optional<AppUser> findByEmail(String email);

    /**
     * Users in id order, a page at a time.
     *
     * @param state only users in this state, or null for all
     * @param afterId only ids above this one, or null from the start
     * @param limit at most this many
     * @return the users
     */
    List<AppUser> list(UserState state, Long afterId, int limit);

    /**
     * @param state a state
     * @return how many users are in it
     */
    int count(UserState state);

    /**
     * The names shown of some users.
     *
     * @param ids the users
     * @return the names by id; users that are gone are left out
     */
    Map<Long, String> displayNames(Collection<Long> ids);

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
     * @param displayName the name shown
     * @param email the e-mail, stored form, or null
     * @param emailVerified whether it is verified
     * @param state the state
     * @param at now
     * @return the user
     */
    AppUser create(
            String displayName, String email, boolean emailVerified, UserState state, Instant at);

    /**
     * Adds a login to a user.
     *
     * @param userId the user
     * @param method the login method's slug
     * @param provider the identity's namespace
     * @param subject the provider's id of the user
     * @param at now
     */
    void addLogin(long userId, String method, String provider, String subject, Instant at);

    /**
     * Adds a local account to a user.
     *
     * @param userId the user
     * @param userName the user name, stored form
     * @param passwordHash the hash
     * @param at now
     */
    void addCredential(long userId, String userName, String passwordHash, Instant at);

    /**
     * Replaces a password hash (a rehash at sign-in, or a new password).
     *
     * @param userId the user
     * @param passwordHash the hash
     * @param at now
     */
    void setPasswordHash(long userId, String passwordHash, Instant at);

    /**
     * Sets a new password, and deletes the user's password reset links (a new password ends them).
     *
     * @param userId the user
     * @param passwordHash the hash
     * @param mustChange whether the user must set another at the next sign-in
     * @param at now
     * @return false when the user has no local account
     */
    boolean setPassword(long userId, String passwordHash, boolean mustChange, Instant at);

    /**
     * Ends every session of a user: raises its session version.
     *
     * @param userId the user
     * @return the new version
     */
    int bumpSessionVersion(long userId);

    /**
     * Whether a user must set a new password before anything else.
     *
     * @param userId the user
     * @return true when an admin set the password and the user has not changed it since
     */
    boolean mustChangePassword(long userId);

    /**
     * Makes a user active, recording who approved it when nobody had.
     *
     * @param id the user
     * @param from the state it must be in
     * @param by the admin
     * @param at now
     * @return false when the user is gone or not in {@code from}
     */
    boolean activate(long id, UserState from, long by, Instant at);

    /**
     * Disables a user that is not disabled.
     *
     * @param id the user
     * @return false when the user is gone or already disabled
     */
    boolean disable(long id);

    /**
     * Deletes a pending user with its logins and local account.
     *
     * @param id the user
     * @return false when the user is gone or not pending
     */
    boolean deletePending(long id);

    /**
     * Updates what the provider says about a user.
     *
     * @param id the user
     * @param displayName the name shown
     * @param email the e-mail, stored form, or null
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
     * @param subject the provider's id of the user
     * @param at now
     */
    void loginUsed(String provider, String subject, Instant at);
}
