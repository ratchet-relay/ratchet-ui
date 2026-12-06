package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.event.UserSessionsEndedEvent;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.UserAdminService;
import com.ratchetrelay.ui.support.LocalAccountRules;
import java.time.Clock;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

/** The {@link UserAdminService} over the user tables. */
public final class UserAdminServiceImpl implements UserAdminService {

    private final ApplicationEventPublisher events;
    private final Database database;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final Clock clock;

    /**
     * @param database the database
     * @param users the users
     * @param encoder the password encoder
     * @param audit the audit log
     * @param clock the clock
     * @param events where {@link UserSessionsEndedEvent} goes
     */
    public UserAdminServiceImpl(
            Database database,
            UserRepository users,
            PasswordEncoder encoder,
            AuditService audit,
            Clock clock,
            ApplicationEventPublisher events) {
        this.events = events;
        this.database = database;
        this.users = users;
        this.encoder = encoder;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public List<AppUser> pending() {
        return users.list(UserState.PENDING, null, MAX_PENDING);
    }

    @Override
    public int pendingCount() {
        return users.count(UserState.PENDING);
    }

    @Override
    public List<AppUser> list(UserState state, Long afterId) {
        return users.list(state, afterId, PAGE);
    }

    @Override
    public AppUser approve(long id, long adminId) {
        return database.inTransaction(() -> {
            if (!users.activate(id, UserState.PENDING, adminId, clock.instant())) {
                throw notIn(id, "pending");
            }

            record("user.approve", id, adminId, null);
            return users.find(id).orElseThrow();
        });
    }

    @Override
    public void refuse(long id, long adminId) {
        database.inTransaction(() -> {
            AppUser user = users.find(id).orElseThrow(() -> notFound(id));

            if (!users.deletePending(id)) {
                throw notIn(id, "pending");
            }

            record("user.refuse", id, adminId, user.displayName());
            return null;
        });
        events.publishEvent(new UserSessionsEndedEvent(id, null));
    }

    @Override
    public AppUser disable(long id, long adminId) {
        if (id == adminId) {
            throw new RefusedException(
                    RefusedException.Reason.SELF, "an admin cannot disable their own account");
        }

        AppUser disabled =
                database.inTransaction(() -> {
                    if (!users.disable(id)) {
                        users.find(id).orElseThrow(() -> notFound(id));
                        throw new RefusedException(
                                RefusedException.Reason.STATE,
                                "user " + id + " is disabled already");
                    }

                    record("user.disable", id, adminId, null);
                    return users.find(id).orElseThrow();
                });
        events.publishEvent(new UserSessionsEndedEvent(id, null));
        return disabled;
    }

    @Override
    public AppUser enable(long id, long adminId) {
        return database.inTransaction(() -> {
            if (!users.activate(id, UserState.DISABLED, adminId, clock.instant())) {
                throw notIn(id, "disabled");
            }

            record("user.enable", id, adminId, null);
            return users.find(id).orElseThrow();
        });
    }

    @Override
    public void setPassword(long id, String password, long adminId) {
        if (id == adminId) {
            throw new RefusedException(
                    RefusedException.Reason.SELF,
                    "change your own password with PUT /api/session/password");
        }

        users.find(id).orElseThrow(() -> notFound(id));
        String userName =
                users.localUserName(id)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NO_LOCAL_ACCOUNT,
                                        "user " + id + " has no local account"));

        try {
            LocalAccountRules.password(password, userName);
        } catch (IllegalArgumentException e) {
            throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
        }

        String hash = encoder.encode(password);
        database.inTransaction(() -> {
            if (!users.setPassword(id, hash, true, clock.instant())) {
                throw new RefusedException(
                        RefusedException.Reason.NO_LOCAL_ACCOUNT,
                        "user " + id + " has no local account");
            }

            record("user.password-set", id, adminId, null);
            return null;
        });
    }

    private void record(String action, long id, long adminId, String name) {
        audit.record(
                AuditEvent.builder(action, AuditOutcome.OK)
                        .userId(adminId)
                        .target(Long.toString(id))
                        .detail("name", name)
                        .build());
    }

    private RefusedException notIn(long id, String state) {
        users.find(id).orElseThrow(() -> notFound(id));
        return new RefusedException(
                RefusedException.Reason.STATE, "user " + id + " is not " + state);
    }

    private static RefusedException notFound(long id) {
        return new RefusedException(RefusedException.Reason.NOT_FOUND, "no user " + id);
    }
}
