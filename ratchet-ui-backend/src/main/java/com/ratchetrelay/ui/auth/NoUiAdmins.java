package com.ratchetrelay.ui.auth;

/** The {@link UiAdmins} until certificates exist (U3): nobody is an admin. */
public final class NoUiAdmins implements UiAdmins {

    @Override
    public boolean isAdmin(long userId) {
        return false;
    }
}
