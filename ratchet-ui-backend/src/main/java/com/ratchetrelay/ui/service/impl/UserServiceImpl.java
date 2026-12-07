package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserAccount;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.UserService;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/** The {@link UserService} over the {@link UserRepository}. */
public final class UserServiceImpl implements UserService {

    private final UserRepository users;
    private final RegistrationSettingService registration;

    /**
     * @param users the users
     * @param registration whether local accounts need a confirmed address
     */
    public UserServiceImpl(UserRepository users, RegistrationSettingService registration) {
        this.users = users;
        this.registration = registration;
    }

    @Override
    public Optional<AppUser> find(long id) {
        return users.find(id);
    }

    @Override
    public Map<Long, String> displayNames(Collection<Long> ids) {
        return users.displayNames(ids);
    }

    @Override
    public UserAccount account(AppUser user) {
        Optional<String> userName = users.localUserName(user.id());
        boolean mustChange = userName.isPresent() && users.mustChangePassword(user.id());
        return new UserAccount(user, userName.orElse(null), mustChange, users.logins(user.id()));
    }

    @Override
    public boolean mustConfirmEmail(long userId) {
        // Cheapest first: most users hold a confirmed or verified address.
        Optional<AppUser> user = users.find(userId);

        if (user.isEmpty() || (user.get().email().isPresent() && user.get().emailVerified())) {
            return false;
        }

        return users.localUserName(userId).isPresent()
                && registration.localEmailVerificationRequired();
    }

    @Override
    public boolean mustChangePassword(long userId) {
        return users.mustChangePassword(userId);
    }
}
