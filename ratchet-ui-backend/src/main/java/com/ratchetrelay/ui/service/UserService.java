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
     * Whether any user exists (wizard step 9 is done).
     *
     * @return true when one does; false before the database exists
     */
    boolean any();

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
     * Whether a user must change its password before anything else.
     *
     * @param userId the user
     * @return true when it must
     */
    boolean mustChangePassword(long userId);
}
