package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.unlock.Passkey;
import com.ratchetrelay.ui.model.unlock.PasskeyState;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserLogin;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.LockoutGuardService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The {@link LockoutGuardService}: the rules in force, with the one change applied, against the
 * user's logins.
 */
public final class LockoutGuardServiceImpl implements LockoutGuardService {

    private final UserRepository users;
    private final UnlockMethodRepository unlockMethods;
    private final LoginMethodService loginMethods;
    private final RegistrationSettingService registration;

    /**
     * @param users the users and their logins
     * @param unlockMethods the users' passkeys
     * @param loginMethods the login methods
     * @param registration the allowed domains and the verification setting
     */
    public LockoutGuardServiceImpl(
            UserRepository users,
            UnlockMethodRepository unlockMethods,
            LoginMethodService loginMethods,
            RegistrationSettingService registration) {
        this.users = users;
        this.unlockMethods = unlockMethods;
        this.loginMethods = loginMethods;
        this.registration = registration;
    }

    @Override
    public void checkMethod(long userId, String slug, boolean enabledAfter) {
        Rules after = Rules.current(loginMethods.list(), registration);
        after.enabled.put(slug, enabledAfter);
        require(userId, after, "it turns off the last way you sign in (" + slug + ")");
    }

    @Override
    public void checkDomains(long userId, AllowedDomains domains) {
        Rules after = Rules.current(loginMethods.list(), registration);
        after.domains = domains;
        require(
                userId,
                after,
                "your e-mail address is not in the domain list, and you have no other way to"
                        + " sign in");
    }

    @Override
    public void checkLocalEmailVerification(long userId, boolean on) {
        Rules after = Rules.current(loginMethods.list(), registration);
        after.verification = on;
        require(
                userId,
                after,
                "your account's e-mail address is not confirmed, and you have no other way to"
                        + " sign in; confirm it first");
    }

    private void require(long userId, Rules after, String why) {
        if (!canSignIn(userId, after)) {
            throw new RefusedException(
                    RefusedException.Reason.LOCKS_YOU_OUT,
                    "this change would stop you signing in: " + why);
        }
    }

    private boolean canSignIn(long userId, Rules rules) {
        Optional<AppUser> found = users.find(userId);

        if (found.isEmpty()) {
            return true;
        }

        AppUser user = found.get();
        boolean verified = user.email().isPresent() && user.emailVerified();

        for (UserLogin login : users.logins(userId)) {
            boolean admitted =
                    rules.domains.allowsAny()
                            || (verified && rules.domains.admits(user.email().orElseThrow()));

            if (rules.isEnabled(login.method()) && admitted) {
                return true;
            }
        }

        if (users.localUserName(userId).isPresent()
                && rules.isEnabled(LoginMethod.LOCAL_SLUG)
                && (!rules.verification || verified)) {
            return true;
        }

        if (rules.isEnabled(LoginMethod.PASSKEY_SLUG)) {
            for (Passkey p : unlockMethods.passkeys(userId)) {
                if (p.state() == PasskeyState.READY) {
                    return true;
                }
            }
        }

        return false;
    }

    /** The sign-in rules, as they are or would be after one change. */
    private static final class Rules {

        private final Map<String, Boolean> enabled = new HashMap<>();
        private AllowedDomains domains;
        private boolean verification;

        private static Rules current(
                List<LoginMethod> methods, RegistrationSettingService registration) {
            Rules r = new Rules();

            for (LoginMethod m : methods) {
                r.enabled.put(m.slug(), m.enabled());
            }

            r.domains = registration.current().allowedDomains();
            r.verification = registration.current().localEmailVerification();
            return r;
        }

        private boolean isEnabled(String slug) {
            return enabled.getOrDefault(slug, false);
        }
    }
}
