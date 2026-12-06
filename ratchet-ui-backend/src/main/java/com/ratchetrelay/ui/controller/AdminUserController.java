package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.common.PageResponse;
import com.ratchetrelay.ui.dto.user.PasswordSetRequest;
import com.ratchetrelay.ui.dto.user.UserResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.security.Authorities;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.UserAdminService;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Registrations and users, for UI admins ({@code /api/admin} needs {@link Authorities#ADMIN}).
 * Errors: {@code not-found} 404; {@code state}, {@code self}, {@code no-local-account} 409; {@code
 * invalid} 400.
 */
@RestController
@RequestMapping("/api/admin")
public class AdminUserController {

    private final UserAdminService admin;
    private final UserRepository users;
    private final LoginMethodService loginMethods;

    AdminUserController(
            UserAdminService admin, UserRepository users, LoginMethodService loginMethods) {
        this.admin = admin;
        this.users = users;
        this.loginMethods = loginMethods;
    }

    /** Users waiting for approval, oldest first. */
    @GetMapping("/registrations")
    List<UserResponse> registrations() {
        return views(admin.pending());
    }

    /** Approves a pending user. */
    @PostMapping("/registrations/{id}/approve")
    UserResponse approve(@PathVariable long id, Authentication authentication) {
        return view(admin.approve(id, adminId(authentication)));
    }

    /** Refuses a pending user: deletes it. */
    @PostMapping("/registrations/{id}/refuse")
    ResponseEntity<Void> refuse(@PathVariable long id, Authentication authentication) {
        admin.refuse(id, adminId(authentication));
        return ResponseEntity.noContent().build();
    }

    /**
     * Users in id order, 100 a page; {@code next} is the {@code after} of the next page.
     *
     * @param state only pending, active or disabled users
     * @param after ids above this one
     */
    @GetMapping("/users")
    PageResponse<UserResponse> users(
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String after) {
        UserState wanted;
        Long afterId;

        try {
            wanted = state == null || state.isBlank() ? null : UserState.fromId(state.strip());
            afterId = after == null || after.isBlank() ? null : Long.valueOf(after.strip());
        } catch (IllegalArgumentException e) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID,
                    "state is pending, active or disabled; after is a user id");
        }

        List<AppUser> page = admin.list(wanted, afterId);
        Long next = page.size() == UserAdminService.PAGE ? page.get(page.size() - 1).id() : null;
        return new PageResponse<>(views(page), next);
    }

    /** Disables a user; its sessions end at their next request. */
    @PostMapping("/users/{id}/disable")
    UserResponse disable(@PathVariable long id, Authentication authentication) {
        return view(admin.disable(id, adminId(authentication)));
    }

    /** Enables a disabled user. */
    @PostMapping("/users/{id}/enable")
    UserResponse enable(@PathVariable long id, Authentication authentication) {
        return view(admin.enable(id, adminId(authentication)));
    }

    /** Sets a user's local password; the user must change it before anything else. */
    @PutMapping("/users/{id}/password")
    ResponseEntity<Void> setPassword(
            @PathVariable long id,
            @RequestBody PasswordSetRequest body,
            Authentication authentication) {
        admin.setPassword(id, body.password(), adminId(authentication));
        return ResponseEntity.noContent().build();
    }

    private UserResponse view(AppUser user) {
        return UserResponse.of(user, users, loginMethods);
    }

    private List<UserResponse> views(List<AppUser> list) {
        List<UserResponse> out = new ArrayList<>();

        for (AppUser u : list) {
            out.add(view(u));
        }

        return out;
    }

    private static long adminId(Authentication authentication) {
        return SessionUser.of(authentication).orElseThrow().id();
    }
}
