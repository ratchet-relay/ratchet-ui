package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.auth.LoginMethodRequest;
import com.ratchetrelay.ui.dto.auth.LoginMethodResponse;
import com.ratchetrelay.ui.dto.auth.LoginMethodTestResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodChange;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.LockoutGuardService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.SetupService;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The login methods after setup, for UI admins: the same bodies and rules as the wizard's
 * authentication step, and one more: the last enabled method cannot be disabled or deleted ({@code
 * last-method} 409), as nobody could sign in.
 */
@RestController
@RequestMapping("/api/admin/providers")
public class AdminLoginMethodController {

    private final LoginMethodService loginMethods;
    private final SetupService setup;
    private final LockoutGuardService guard;

    AdminLoginMethodController(
            LoginMethodService loginMethods, SetupService setup, LockoutGuardService guard) {
        this.loginMethods = loginMethods;
        this.setup = setup;
        this.guard = guard;
    }

    /** Every method, presets included; never a client secret. */
    @GetMapping
    List<LoginMethodResponse> list() {
        List<LoginMethodResponse> out = new ArrayList<>();

        for (LoginMethod m : loginMethods.list()) {
            out.add(view(m));
        }

        return out;
    }

    /** Adds a method. OIDC: the issuer's discovery document must be readable. */
    @PostMapping
    ResponseEntity<LoginMethodResponse> add(@RequestBody LoginMethodRequest body) {
        if (body.kind() == null) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "kind is needed: oidc, github or local");
        }

        LoginMethod created =
                loginMethods.create(
                        body.change().kind(kind(body.kind())).slug(body.slug()).build());
        return ResponseEntity.status(HttpStatus.CREATED).body(view(created));
    }

    /** Changes a stored method; a client secret left out stays. */
    @PutMapping("/{slug}")
    LoginMethodResponse update(@PathVariable String slug, @RequestBody LoginMethodRequest body) {
        LoginMethodChange.Builder change = body.change().slug(body.slug());

        if (body.kind() != null) {
            change.kind(kind(body.kind()));
        }

        if (Boolean.FALSE.equals(body.enabled())) {
            requireAnotherEnabled(slug);
            guard.checkMethod(caller(), slug, false);
        }

        return view(loginMethods.update(slug, change.build()));
    }

    /** Deletes a stored method; its users keep their other methods. */
    @DeleteMapping("/{slug}")
    ResponseEntity<Void> delete(@PathVariable String slug) {
        requireAnotherEnabled(slug);
        guard.checkMethod(caller(), slug, false);
        loginMethods.delete(slug);
        return ResponseEntity.noContent().build();
    }

    /** Tests a method now (OIDC: reads the discovery document). */
    @PostMapping("/{slug}/test")
    LoginMethodTestResponse test(@PathVariable String slug) {
        return LoginMethodTestResponse.of(loginMethods.test(slug));
    }

    /**
     * Refuses when the method is enabled and no other enabled method would be left. Passkey sign-in
     * does not count as another: a new account cannot be made through it.
     */
    private void requireAnotherEnabled(String slug) {
        boolean enabled = false;
        boolean other = false;

        for (LoginMethod m : loginMethods.list()) {
            if (m.slug().equals(slug)) {
                enabled = m.enabled() && m.kind() != LoginMethodKind.PASSKEY;
            } else if (m.enabled() && m.kind() != LoginMethodKind.PASSKEY) {
                other = true;
            }
        }

        if (enabled && !other) {
            throw new RefusedException(
                    RefusedException.Reason.LAST_METHOD,
                    "this is the last enabled login method: nobody could sign in; enable another first");
        }
    }

    /** The admin making the change. */
    private static long caller() {
        return SessionUser.of(SecurityContextHolder.getContext().getAuthentication())
                .map(SessionUser::id)
                .orElseThrow(() -> new IllegalStateException("an admin route without a user"));
    }

    private LoginMethodResponse view(LoginMethod m) {
        return LoginMethodResponse.of(m, setup.publicUrl().map(PublicUrl::value).orElse(null));
    }

    private static LoginMethodKind kind(String id) {
        try {
            return LoginMethodKind.fromId(id);
        } catch (IllegalArgumentException e) {
            throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
        }
    }
}
