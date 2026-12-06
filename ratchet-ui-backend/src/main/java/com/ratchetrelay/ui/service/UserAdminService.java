package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserState;
import java.util.List;

/**
 * What UI admins do to users: approve or refuse registrations, disable and enable users, set a
 * local password. Every change is audited, in the transaction of the change. The caller checks that
 * the admin is one; the admin's id is recorded.
 */
public interface UserAdminService {

    /** Users in one page of {@link #list}. */
    int PAGE = 100;

    /** The most pending users {@link #pending} gives. */
    int MAX_PENDING = 1000;

    /**
     * Users waiting for approval, oldest first.
     *
     * @return at most {@link #MAX_PENDING} users
     */
    List<AppUser> pending();

    /**
     * @return how many users wait for approval (the pending indicator)
     */
    int pendingCount();

    /**
     * Users in id order, a page at a time.
     *
     * @param state only this state, or null for all
     * @param afterId ids above this one, or null from the start
     * @return at most {@link #PAGE} users
     */
    List<AppUser> list(UserState state, Long afterId);

    /**
     * Approves a pending user: it becomes active.
     *
     * @param id the user
     * @param adminId the admin
     * @return the user
     * @throws com.ratchetrelay.ui.exception.RefusedException NOT_FOUND, or STATE when not pending
     */
    AppUser approve(long id, long adminId);

    /**
     * Refuses a pending user: deletes it, with its logins and local account.
     *
     * @param id the user
     * @param adminId the admin
     * @throws com.ratchetrelay.ui.exception.RefusedException NOT_FOUND, or STATE when not pending
     */
    void refuse(long id, long adminId);

    /**
     * Disables an active or pending user; its sessions end at their next request.
     *
     * @param id the user
     * @param adminId the admin
     * @return the user
     * @throws com.ratchetrelay.ui.exception.RefusedException NOT_FOUND, SELF, or STATE when already
     *     disabled
     */
    AppUser disable(long id, long adminId);

    /**
     * Enables a disabled user: it becomes active (approved by this admin when nobody had approved
     * it).
     *
     * @param id the user
     * @param adminId the admin
     * @return the user
     * @throws com.ratchetrelay.ui.exception.RefusedException NOT_FOUND, or STATE when not disabled
     */
    AppUser enable(long id, long adminId);

    /**
     * Sets a user's local password; the user must set another before anything else. Sessions are
     * not ended (disable the user for that), but they are held to the password change at their next
     * request.
     *
     * @param id the user
     * @param password the password; never kept, logged or audited
     * @param adminId the admin
     * @throws com.ratchetrelay.ui.exception.RefusedException NOT_FOUND, SELF, NO_LOCAL_ACCOUNT, or
     *     INVALID (rules)
     */
    void setPassword(long id, String password, long adminId);
}
