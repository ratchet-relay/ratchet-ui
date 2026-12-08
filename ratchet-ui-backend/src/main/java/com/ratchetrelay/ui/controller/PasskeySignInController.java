package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.auth.SessionResponse;
import com.ratchetrelay.ui.dto.unlock.PasskeyCredentialRequest;
import com.ratchetrelay.ui.dto.unlock.PasskeyOptionsResponse;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.unlock.Passkey;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.security.PasskeyCeremony;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.security.SignInGate;
import com.ratchetrelay.ui.service.EmailAddressService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.SignInService;
import com.ratchetrelay.ui.service.UiAdminService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import com.ratchetrelay.ui.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/**
 * Passkey sign-in (U3a), when the installer turned the {@code passkey} login method on: one
 * ceremony signs in, and with the PRF output also unlocks the new session. Open; the same setup
 * rule as every method (during setup only the setup session signs in, as the first user).
 */
@RestController
@RequestMapping("/api/auth/passkey")
@Tag(name = "Sign-in", description = "Sign-in, registration, password reset and e-mail links.")
public class PasskeySignInController {

  private final LoginMethodService loginMethods;
  private final SignInGate gate;
  private final UnlockMethodService unlockMethods;
  private final SignInService signIns;
  private final UserService users;
  private final UiAdminService admins;
  private final SetupService setup;
  private final EmailAddressService addresses;
  private final SecurityContextRepository contexts;
  private final JsonMapper json;

  PasskeySignInController(
      LoginMethodService loginMethods,
      SignInGate gate,
      UnlockMethodService unlockMethods,
      SignInService signIns,
      UserService users,
      UiAdminService admins,
      SetupService setup,
      EmailAddressService addresses,
      SecurityContextRepository contexts,
      JsonMapper json) {
    this.loginMethods = loginMethods;
    this.gate = gate;
    this.unlockMethods = unlockMethods;
    this.signIns = signIns;
    this.users = users;
    this.admins = admins;
    this.setup = setup;
    this.addresses = addresses;
    this.contexts = contexts;
    this.json = json;
  }

  /**
   * Request options for any discoverable passkey, with the PRF extension. 403 {@code methodOff}.
   */
  @PostMapping("/options")
  @Operation(
      summary = "Start a passkey sign-in",
      description = "Request options for any discoverable passkey, with the PRF extension.")
  @ApiResponse(responseCode = "200", description = "The WebAuthn request options.")
  @ApiResponse(
      responseCode = "403",
      description = "`methodOff`; `setup` (only the setup session signs in).")
  @ApiResponse(responseCode = "503", description = "`recovery`: not a recovery session.")
  PasskeyOptionsResponse options(Authentication current, HttpServletRequest request) {
    gate.mode(current, LoginMethod.PASSKEY_SLUG);
    requireOn();
    PasskeyCeremony c = unlockMethods.signInOptions();
    request.getSession().setAttribute(c.attribute(), c);
    return new PasskeyOptionsResponse(json.readTree(c.json()));
  }

  /**
   * Signs in with a passkey: 200 with the session (and {@code unlock}); 401 {@code
   * wrongCredentials}, 429 {@code limited}, 403 {@code disabled}, {@code methodOff}, {@code setup}.
   */
  @PostMapping
  @Operation(
      summary = "Sign in with a passkey",
      description = "With the PRF output, the new session is unlocked too.")
  @ApiResponse(responseCode = "200", description = "The new session.")
  @ApiResponse(
      responseCode = "400",
      description = "`webauthnFailed`: the answer does not check out; `invalid`: the PRF output.")
  @ApiResponse(responseCode = "401", description = "`wrongCredentials`.")
  @ApiResponse(responseCode = "403", description = "`disabled`, `methodOff`, `setup`.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`state`: no ceremony waits (ask for options first), or a second recovery" + " account.")
  @ApiResponse(responseCode = "429", description = "`limited`.")
  @ApiResponse(responseCode = "503", description = "`recovery`: not a recovery session.")
  SessionResponse signIn(
      @RequestBody PasskeyCredentialRequest body,
      Authentication current,
      HttpServletRequest request,
      HttpServletResponse response) {
    SignInMode mode = gate.mode(current, LoginMethod.PASSKEY_SLUG);
    requireOn();
    PasskeyCeremony c = UnlockController.take(PasskeyCeremony.Kind.SIGN_IN, request);
    byte[] prf = UnlockController.prf(body.prf());
    String client = request.getRemoteAddr();
    Passkey passkey = unlockMethods.signIn(c, UnlockController.credential(body), client);
    AppUser user = signIns.passkey(passkey.userId(), passkey.id(), client, mode);
    Sessions.signIn(user, mode, request, response, contexts);
    String session = request.getSession().getId();

    if (user.state() == UserState.ACTIVE) {
      unlockMethods.unlockAtSignIn(passkey, session, prf, client);
    }

    return SessionResponse.of(
        users.account(user),
        current,
        loginMethods,
        admins,
        setup,
        addresses.pending(user.id()).orElse(null),
        unlockMethods.state(user.id(), session));
  }

  private void requireOn() {
    if (loginMethods.find(LoginMethod.PASSKEY_SLUG).filter(LoginMethod::enabled).isEmpty()) {
      throw new SignInRefusedException(
          SignInRefusedException.Reason.METHOD_OFF, "passkey sign-in is off");
    }
  }
}
