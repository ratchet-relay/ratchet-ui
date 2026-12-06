package com.ratchetrelay.ui;

import com.ratchetrelay.ui.auth.UiAdmins;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The tests' {@link UiAdmins}: nobody until a test names a user ({@link #grant}). Until U3 the real
 * one says no for everyone; {@link RunningUi} puts this one in its place.
 */
public final class TestUiAdmins implements UiAdmins {

    private final Set<Long> admins = ConcurrentHashMap.newKeySet();

    /**
     * Makes a user an admin from its next request on.
     *
     * @param userId the user
     */
    public void grant(long userId) {
        admins.add(userId);
    }

    /**
     * Takes a user's admin rights away from its next request on.
     *
     * @param userId the user
     */
    public void revoke(long userId) {
        admins.remove(userId);
    }

    @Override
    public boolean isAdmin(long userId) {
        return admins.contains(userId);
    }
}
