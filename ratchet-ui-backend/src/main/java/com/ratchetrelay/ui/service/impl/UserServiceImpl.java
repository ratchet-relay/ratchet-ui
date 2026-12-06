package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserAccount;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.UserService;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/** The {@link UserService} over the {@link UserRepository}. */
public final class UserServiceImpl implements UserService {

    private final UserRepository users;

    /**
     * @param users the users
     */
    public UserServiceImpl(UserRepository users) {
        this.users = users;
    }

    @Override
    public Optional<AppUser> find(long id) {
        return users.find(id);
    }

    @Override
    public boolean any() {
        return users.any();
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
    public boolean mustChangePassword(long userId) {
        return users.mustChangePassword(userId);
    }
}
