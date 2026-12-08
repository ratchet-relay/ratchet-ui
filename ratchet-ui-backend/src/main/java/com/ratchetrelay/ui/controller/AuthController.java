package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.auth.EmailTokenRequest;
import com.ratchetrelay.ui.dto.auth.LoginRequest;
import com.ratchetrelay.ui.dto.auth.PasswordResetConfirmRequest;
import com.ratchetrelay.ui.dto.auth.PasswordResetRequest;
import com.ratchetrelay.ui.dto.auth.RegisterRequest;
import com.ratchetrelay.ui.dto.auth.SessionResponse;
import com.ratchetrelay.ui.dto.auth.SignInMethodResponse;
import com.ratchetrelay.ui.dto.auth.SignInMethodsResponse;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.mail.Mailer;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.model.auth.ProviderLogo;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.security.SignInGate;
import com.ratchetrelay.ui.service.EmailAddressService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.PasswordResetService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.SignInService;
import com.ratchetrelay.ui.service.UiAdminService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import com.ratchetrelay.ui.service.UserService;
import com.ratchetrelay.ui.support.ApiNames;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Signing in: the methods for the sign-in page, and local accounts (sign-in, registration, address
 * confirmation, password reset by mail). OIDC and GitHub sign in through {@code
 * /oauth2/authorization/<slug>} (Spring Security).
 */
@RestController
@RequestMapping("/api/auth")
@Tag(name = "Sign-in", description = "Sign-in, registration, password reset and e-mail links.")
public class AuthController {

  private final LoginMethodService loginMethods;
  private final RegistrationSettingService registration;
  private final SetupService setup;
  private final SignInService signIns;
  private final SignInGate gate;
  private final UserService users;
  private final SecurityContextRepository contexts;
  private final UiAdminService admins;
  private final EmailAddressService addresses;
  private final PasswordResetService resets;
  private final Mailer mailer;
  private final UnlockMethodService unlockMethods;

  AuthController(
      LoginMethodService loginMethods,
      RegistrationSettingService registration,
      SetupService setup,
      SignInService signIns,
      SignInGate gate,
      UserService users,
      SecurityContextRepository contexts,
      UiAdminService admins,
      EmailAddressService addresses,
      PasswordResetService resets,
      Mailer mailer,
      UnlockMethodService unlockMethods) {
    this.unlockMethods = unlockMethods;
    this.addresses = addresses;
    this.resets = resets;
    this.mailer = mailer;
    this.admins = admins;
    this.loginMethods = loginMethods;
    this.registration = registration;
    this.setup = setup;
    this.signIns = signIns;
    this.gate = gate;
    this.users = users;
    this.contexts = contexts;
  }

  /** The enabled methods, and whether local sign-in and registration are on. Open to anyone. */
  @GetMapping("/methods")
  @Operation(
      summary = "The sign-in methods",
      description =
          "The enabled methods (OIDC and GitHub with their start URL), and whether local"
              + " sign-in, registration, password reset and passkeys are on.")
  @ApiResponse(responseCode = "200", description = "The methods.")
  SignInMethodsResponse methods() {
    List<SignInMethodResponse> out = new ArrayList<>();
    boolean local = false;
    boolean passkey = false;

    for (LoginMethod m : loginMethods.list()) {
      if (!m.enabled()) {
        continue;
      }

      boolean isLocal = m.kind() == LoginMethodKind.LOCAL;
      boolean isPasskey = m.kind() == LoginMethodKind.PASSKEY;
      local |= isLocal;
      passkey |= isPasskey;
      out.add(
          new SignInMethodResponse(
              m.slug(),
              m.kind().id(),
              ProviderLogo.of(m).map(ApiNames::of).orElse(null),
              m.displayName(),
              isLocal || isPasskey ? null : "/oauth2/authorization/" + m.slug()));
    }

    boolean mail = mailer.isOn();
    return new SignInMethodsResponse(
        out,
        local,
        local && setup.isDone(),
        registration.current().mode().map(RegistrationMode::id).orElse(null),
        local && mail && setup.isDone(),
        local && mail,
        passkey);
  }

  /** Local sign-in. 401 for a wrong user name or password (the same for both), 429 when limited. */
  @PostMapping("/login")
  @Operation(summary = "Sign in with a local account")
  @ApiResponse(responseCode = "200", description = "The new session.")
  @ApiResponse(
      responseCode = "401",
      description = "`wrongCredentials`: the same for a wrong user name or password.")
  @ApiResponse(responseCode = "403", description = "`disabled`, `methodOff`, `setup`.")
  @ApiResponse(responseCode = "409", description = "`state`: a second recovery account.")
  @ApiResponse(responseCode = "429", description = "`limited`.")
  @ApiResponse(responseCode = "503", description = "`recovery`: not a recovery session.")
  SessionResponse login(
      @RequestBody LoginRequest body,
      Authentication current,
      HttpServletRequest request,
      HttpServletResponse response) {
    SignInMode mode = gate.mode(current, LoginMethod.LOCAL_SLUG);
    requireLocal();
    AppUser user = signIns.local(body.userName(), body.password(), request.getRemoteAddr(), mode);
    Sessions.signIn(user, mode, request, response, contexts);
    return SessionResponse.of(
        users.account(user),
        current,
        loginMethods,
        admins,
        addresses.pending(user.id()).orElse(null),
        unlockMethods.state(user.id(), request.getSession().getId()));
  }

  /**
   * Local registration, once setup is finished (the first account is made in the wizard), or from a
   * recovery session (the run's recovery account, made active). Signs in.
   */
  @PostMapping("/register")
  @Operation(
      summary = "Register a local account",
      description =
          "Once setup is finished, or from a recovery session (the run's recovery"
              + " account). Signs in; with approval on, the account waits for an admin.")
  @ApiResponse(responseCode = "201", description = "Registered and signed in.")
  @ApiResponse(responseCode = "400", description = "`invalid`: the user name, password or address.")
  @ApiResponse(responseCode = "403", description = "`methodOff`, `setup`.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`exists`: the user name is taken; `emailTaken`; `state`: a second recovery"
              + " account.")
  @ApiResponse(responseCode = "503", description = "`recovery`: not a recovery session.")
  ResponseEntity<SessionResponse> register(
      @RequestBody RegisterRequest body,
      Authentication current,
      HttpServletRequest request,
      HttpServletResponse response) {
    SignInMode mode = gate.mode(current, LoginMethod.LOCAL_SLUG);

    if (mode != SignInMode.NORMAL && mode != SignInMode.RECOVERY) {
      throw new SignInRefusedException(
          SignInRefusedException.Reason.SETUP,
          setup.state() == InstallState.CLUSTER
              ? SetupService.CLUSTER_STEP_SIGN_IN
              : "setup is not finished: make the first account in the setup wizard");
    }

    requireLocal();
    Optional<String> email = addresses.forNewAccount(body.email());
    AppUser user = signIns.registerLocal(body.userName(), body.password(), body.name(), mode);
    email.ifPresent(e -> addresses.sendConfirmation(user.id(), e));
    Sessions.signIn(user, mode, request, response, contexts);
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            SessionResponse.of(
                users.account(user),
                current,
                loginMethods,
                admins,
                addresses.pending(user.id()).orElse(null),
                unlockMethods.state(user.id(), request.getSession().getId())));
  }

  /**
   * Confirms an address through the link's token (open: the link may be opened signed out). 204;
   * 400 {@code tokenInvalid}; 409 {@code emailTaken}; 429 after five bad links a minute.
   */
  @PostMapping("/email/confirm")
  @Operation(
      summary = "Confirm an e-mail address through its link",
      description = "Open: the link may be opened signed out.")
  @ApiResponse(responseCode = "204", description = "Confirmed.")
  @ApiResponse(responseCode = "400", description = "`tokenInvalid`: unknown, used or expired.")
  @ApiResponse(responseCode = "409", description = "`emailTaken`.")
  @ApiResponse(responseCode = "429", description = "`limited`: five bad links a minute.")
  ResponseEntity<Void> confirmEmail(
      @RequestBody EmailTokenRequest body, HttpServletRequest request) {
    addresses.confirm(body.token(), request.getRemoteAddr());
    return ResponseEntity.noContent().build();
  }

  /**
   * Asks for a password reset link. Always 202 and no body, whether or not a mail goes out; 409
   * {@code notAvailable} while mail is off; 429 when this client asked too often.
   */
  @PostMapping("/password-reset")
  @Operation(
      summary = "Ask for a password reset link",
      description = "The same answer whether or not a mail goes out.")
  @ApiResponse(responseCode = "202", description = "Asked.")
  @ApiResponse(responseCode = "409", description = "`notAvailable`: mail is off.")
  @ApiResponse(responseCode = "429", description = "`limited`: this client asked too often.")
  ResponseEntity<Void> passwordReset(
      @RequestBody PasswordResetRequest body, HttpServletRequest request) {
    resets.request(body.email(), request.getRemoteAddr());
    return ResponseEntity.accepted().build();
  }

  /**
   * Sets a new password through the link's token; every session of the user ends; no sign-in. 204;
   * 400 {@code tokenInvalid} or {@code invalid} (the password rules); 429 after five bad links a
   * minute.
   */
  @PostMapping("/password-reset/confirm")
  @Operation(
      summary = "Set a new password through the reset link",
      description = "Every session of the user ends; no sign-in.")
  @ApiResponse(responseCode = "204", description = "Set.")
  @ApiResponse(responseCode = "400", description = "`tokenInvalid`; `invalid`: the password rules.")
  @ApiResponse(responseCode = "429", description = "`limited`: five bad links a minute.")
  ResponseEntity<Void> passwordResetConfirm(
      @RequestBody PasswordResetConfirmRequest body, HttpServletRequest request) {
    resets.confirm(body.token(), body.newPassword(), request.getRemoteAddr());
    return ResponseEntity.noContent().build();
  }

  private void requireLocal() {
    if (loginMethods.find(LoginMethod.LOCAL_SLUG).filter(LoginMethod::enabled).isEmpty()) {
      throw new SignInRefusedException(
          SignInRefusedException.Reason.METHOD_OFF, "local accounts are off");
    }
  }
}
