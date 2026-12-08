package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.auth.LoginMethodRequest;
import com.ratchetrelay.ui.dto.auth.LoginMethodResponse;
import com.ratchetrelay.ui.dto.auth.LoginMethodTestResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodChange;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.LockoutGuardService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.SetupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
 * lastMethod} 409), as nobody could sign in. A recovery session may use them too, without the
 * lock-out guard.
 */
@RestController
@RequestMapping("/api/admin/providers")
@Tag(
    name = "Admin login methods",
    description = "The login methods after setup: OIDC, GitHub, local accounts and passkeys.")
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
  @Operation(summary = "List the login methods", description = "Presets included; never a secret.")
  @ApiResponse(responseCode = "200", description = "Every method.")
  List<LoginMethodResponse> list() {
    List<LoginMethodResponse> out = new ArrayList<>();

    for (LoginMethod m : loginMethods.list()) {
      out.add(view(m));
    }

    return out;
  }

  /** Adds a method. OIDC: the issuer's discovery document must be readable. */
  @PostMapping
  @Operation(
      summary = "Add a login method",
      description = "OIDC: the issuer's discovery document must be readable.")
  @ApiResponse(responseCode = "201", description = "The method, with its redirect URI.")
  @ApiResponse(responseCode = "400", description = "`invalid`.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`exists`: the slug is taken; `mailRequired`: local accounts while mail is off.")
  ResponseEntity<LoginMethodResponse> add(@RequestBody LoginMethodRequest body) {
    if (body.kind() == null) {
      throw new RefusedException(
          RefusedException.Reason.INVALID, "kind is needed: oidc, github or local");
    }

    LoginMethod created =
        loginMethods.create(body.change().kind(kind(body.kind())).slug(body.slug()).build());
    return ResponseEntity.status(HttpStatus.CREATED).body(view(created));
  }

  /** Changes a stored method; a client secret left out stays. */
  @PutMapping("/{slug}")
  @Operation(summary = "Change a login method", description = "A client secret left out stays.")
  @ApiResponse(responseCode = "200", description = "The method as changed.")
  @ApiResponse(responseCode = "400", description = "`invalid`.")
  @ApiResponse(responseCode = "404", description = "`notFound`.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`preset` (set by properties), `lastMethod` (the last enabled one), `locksYouOut`"
              + " (the caller could not sign in), `mailRequired` (local accounts on while mail is"
              + " off).")
  LoginMethodResponse update(@PathVariable String slug, @RequestBody LoginMethodRequest body) {
    LoginMethodChange.Builder change = body.change().slug(body.slug());

    if (body.kind() != null) {
      change.kind(kind(body.kind()));
    }

    if (Boolean.FALSE.equals(body.enabled())) {
      requireAnotherEnabled(slug);
      guardMethod(slug);
    }

    return view(loginMethods.update(slug, change.build()));
  }

  /** Deletes a stored method; its users keep their other methods. */
  @DeleteMapping("/{slug}")
  @Operation(summary = "Delete a login method", description = "Its users keep their other methods.")
  @ApiResponse(responseCode = "204", description = "Deleted.")
  @ApiResponse(responseCode = "404", description = "`notFound`.")
  @ApiResponse(
      responseCode = "409",
      description = "`preset`, `lastMethod`, `locksYouOut` (the caller could not sign in).")
  ResponseEntity<Void> delete(@PathVariable String slug) {
    requireAnotherEnabled(slug);
    guardMethod(slug);
    loginMethods.delete(slug);
    return ResponseEntity.noContent().build();
  }

  /** Tests a method now (OIDC: reads the discovery document). */
  @PostMapping("/{slug}/test")
  @Operation(
      summary = "Test a login method now",
      description = "OIDC: reads the discovery document.")
  @ApiResponse(responseCode = "200", description = "Whether it works, and why not.")
  @ApiResponse(responseCode = "404", description = "`notFound`.")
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

  /** The lock-out guard before a method goes off, skipped for a recovery session. */
  private void guardMethod(String slug) {
    Optional<Long> caller =
        Sessions.guardedUser(SecurityContextHolder.getContext().getAuthentication());

    if (caller.isPresent()) {
      guard.checkMethod(caller.get(), slug, false);
    }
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
