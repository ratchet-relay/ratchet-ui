package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserAccount;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * Reading users: for the session, the setup wizard, the audit list and the admins' list. Changes go
 * through {@link SignInService}, {@link UserAdminService} and the other services.
 */
public interface UserService {

    /**
     * One user.
     *
     * @param id the id
     * @return the user, empty when gone
     */
    Optional<AppUser> find(long id);

    /**
     * The names shown of some users.
     *
     * @param ids the users
     * @return the names by id; users that are gone are left out
     */
    Map<Long, String> displayNames(Collection<Long> ids);

    /**
     * A user with how it signs in.
     *
     * @param user the user
     * @return its account
     */
    UserAccount account(AppUser user);

    /**
     * Whether a user must confirm its e-mail address before anything else: it has a local account,
     * no confirmed address, and local accounts need one ({@link
     * RegistrationSettingService#localEmailVerificationRequired()}).
     *
     * @param userId the user
     * @return true when it must
     */
    boolean mustConfirmEmail(long userId);

    /**
     * Whether a user must change its password before anything else.
     *
     * @param userId the user
     * @return true when it must
     */
    boolean mustChangePassword(long userId);
}
