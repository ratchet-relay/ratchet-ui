package com.ratchetrelay.ui;

import com.ratchetrelay.ui.service.UiAdminService;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The tests' {@link UiAdminService}: the real check, plus whoever a test names ({@link #grant}).
 * Tests without a server have no proven certificates, so they name their admins here; tests against
 * a server name nobody and get the real answer. {@link RunningUi} puts this one in place of the
 * real one.
 */
public final class TestUiAdmins implements UiAdminService {

    private final UiAdminService real;
    private final Set<Long> admins = ConcurrentHashMap.newKeySet();

    /**
     * @param real the real check
     */
    public TestUiAdmins(UiAdminService real) {
        this.real = real;
    }

    /**
     * Makes a user an admin from its next request on.
     *
     * @param userId the user
     */
    public void grant(long userId) {
        admins.add(userId);
    }

    /**
     * Takes back what {@link #grant} gave, from the user's next request on (the real check still
     * counts).
     *
     * @param userId the user
     */
    public void revoke(long userId) {
        admins.remove(userId);
    }

    @Override
    public boolean isAdmin(long userId) {
        return admins.contains(userId) || real.isAdmin(userId);
    }
}
