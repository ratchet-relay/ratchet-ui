package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.auth.LoginMethodRequest;
import com.ratchetrelay.ui.dto.auth.LoginMethodResponse;
import com.ratchetrelay.ui.dto.auth.LoginMethodTestResponse;
import com.ratchetrelay.ui.dto.mail.SmtpRequest;
import com.ratchetrelay.ui.dto.mail.SmtpResponse;
import com.ratchetrelay.ui.dto.setup.AuthenticationRequest;
import com.ratchetrelay.ui.dto.setup.AuthenticationResponse;
import com.ratchetrelay.ui.dto.setup.DatabaseResponse;
import com.ratchetrelay.ui.dto.setup.FirstAccountRequest;
import com.ratchetrelay.ui.dto.setup.MasterKeyRequest;
import com.ratchetrelay.ui.dto.setup.MasterKeyResponse;
import com.ratchetrelay.ui.dto.setup.PublicUrlRequest;
import com.ratchetrelay.ui.dto.setup.PublicUrlResponse;
import com.ratchetrelay.ui.dto.setup.RecoveryRequest;
import com.ratchetrelay.ui.dto.setup.RecoveryResponse;
import com.ratchetrelay.ui.dto.setup.RegistrationRequest;
import com.ratchetrelay.ui.dto.setup.RegistrationResponse;
import com.ratchetrelay.ui.dto.setup.SetupResponse;
import com.ratchetrelay.ui.dto.setup.SetupTokenRequest;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SetupException;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodChange;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.setup.SetupStep;
import com.ratchetrelay.ui.model.setup.TokenCheck;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import com.ratchetrelay.ui.security.Authorities;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.EmailAddressService;
import com.ratchetrelay.ui.service.LockoutGuardService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.MailSettingService;
import com.ratchetrelay.ui.service.MailSetupService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.SignInService;
import com.ratchetrelay.ui.support.SmtpForms;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The wizard's REST API (setup mode only, but {@code GET /api/setup}). Once the first account is
 * claimed, only a setup session signed in as it reaches these routes ({@link
 * com.ratchetrelay.ui.security.SetupModeFilter}), and a change that would stop it signing in is
 * refused ({@link LockoutGuardService}). {@code POST /api/setup/finish} ends setup mode; the
 * cluster step then runs through the cluster routes.
 */
@RestController
@RequestMapping("/api/setup")
public class SetupController {

  private final SetupService setup;
  private final SecurityContextRepository contexts;
  private final LoginMethodService loginMethods;
  private final RegistrationSettingService registration;
  private final RecoverySettingService recovery;
  private final SignInService signIns;
  private final SmtpForms smtp;
  private final EmailAddressService addresses;
  private final LockoutGuardService guard;

  SetupController(
      SetupService setup,
      SecurityContextRepository contexts,
      LoginMethodService loginMethods,
      RegistrationSettingService registration,
      RecoverySettingService recovery,
      SignInService signIns,
      MailSettingService mailSettings,
      MailSetupService mailSetup,
      EmailAddressService addresses,
      LockoutGuardService guard) {
    this.guard = guard;
    this.smtp = new SmtpForms(mailSettings, mailSetup);
    this.addresses = addresses;
    this.setup = setup;
    this.contexts = contexts;
    this.loginMethods = loginMethods;
    this.registration = registration;
    this.recovery = recovery;
    this.signIns = signIns;
  }

  /** Where setup stands; open to anyone (no values, no secrets). */
  @GetMapping
  SetupResponse status() {
    return SetupResponse.of(
        setup.status(Sessions.hasSetup(SecurityContextHolder.getContext().getAuthentication())));
  }

  /** Step 1: the token from the log opens a setup session. */
  @PostMapping("/session")
  ResponseEntity<?> openSession(
      @RequestBody SetupTokenRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    TokenCheck check = setup.checkToken(body.token(), request.getRemoteAddr());

    switch (check) {
      case ACCEPTED -> {
        request.getSession(true);
        request.changeSessionId();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                "setup", null, List.of(new SimpleGrantedAuthority(Authorities.SETUP))));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        return ResponseEntity.noContent().build();
      }
      case REFUSED -> {
        return problem(
            HttpStatus.UNAUTHORIZED, "the setup token is wrong; it is in the server log");
      }
      case LIMITED -> {
        return problem(HttpStatus.TOO_MANY_REQUESTS, "too many wrong setup tokens; wait a minute");
      }
      default -> {
        return problem(HttpStatus.CONFLICT, "setup is finished");
      }
    }
  }

  /** Step 2, read. */
  @GetMapping("/public-url")
  PublicUrlResponse publicUrl() {
    return setup
        .publicUrl()
        .map(PublicUrlResponse::of)
        .orElse(new PublicUrlResponse(null, null, null));
  }

  /** Step 2. */
  @PutMapping("/public-url")
  PublicUrlResponse setPublicUrl(@RequestBody PublicUrlRequest body) {
    return PublicUrlResponse.of(setup.setPublicUrl(body.url()));
  }

  /** Step 3: the database the start opened (from RATCHET_UI_DB_*). */
  @GetMapping("/database")
  DatabaseResponse database() {
    return DatabaseResponse.of(setup.database());
  }

  /** Step 4, read: the key id, its source and the warning about losing it. */
  @GetMapping("/master-key")
  MasterKeyResponse masterKey() {
    return MasterKeyResponse.of(setup.masterKey());
  }

  /** Step 4: the installer confirms a copy of the master key is kept; the key is then bound. */
  @PutMapping("/master-key")
  SetupResponse confirmMasterKey(@RequestBody MasterKeyRequest body) {
    setup.confirmMasterKey(Boolean.TRUE.equals(body.keyStored()));
    return status();
  }

  /** The authentication step: the login methods, presets included; never a client secret. */
  @GetMapping("/login-methods")
  List<LoginMethodResponse> loginMethods() {
    List<LoginMethodResponse> out = new ArrayList<>();

    for (LoginMethod m : loginMethods.list()) {
      out.add(view(m));
    }

    return out;
  }

  /**
   * The authentication step: adds a method. OIDC: the issuer's discovery document must be readable.
   */
  @PostMapping("/login-methods")
  ResponseEntity<LoginMethodResponse> addLoginMethod(@RequestBody LoginMethodRequest body) {
    setup.requireStepOpen(SetupStep.AUTHENTICATION);

    if (body.kind() == null) {
      throw new RefusedException(
          RefusedException.Reason.INVALID, "kind is needed: oidc, github or local");
    }

    LoginMethod created =
        loginMethods.create(body.change().kind(kind(body.kind())).slug(body.slug()).build());
    return ResponseEntity.status(HttpStatus.CREATED).body(view(created));
  }

  /**
   * The authentication step: changes a stored method; a client secret left out stays. The first
   * account may not disable the last method it signs in with.
   */
  @PutMapping("/login-methods/{slug}")
  LoginMethodResponse updateLoginMethod(
      @PathVariable String slug, @RequestBody LoginMethodRequest body) {
    setup.requireStepOpen(SetupStep.AUTHENTICATION);
    LoginMethodChange.Builder change = body.change().slug(body.slug());

    if (body.kind() != null) {
      change.kind(kind(body.kind()));
    }

    if (Boolean.FALSE.equals(body.enabled())) {
      caller().ifPresent(id -> guard.checkMethod(id, slug, false));
    }

    return view(loginMethods.update(slug, change.build()));
  }

  /**
   * The authentication step: deletes a stored method. The first account may not delete the last
   * method it signs in with.
   */
  @DeleteMapping("/login-methods/{slug}")
  ResponseEntity<Void> deleteLoginMethod(@PathVariable String slug) {
    setup.requireStepOpen(SetupStep.AUTHENTICATION);
    caller().ifPresent(id -> guard.checkMethod(id, slug, false));
    loginMethods.delete(slug);
    return ResponseEntity.noContent().build();
  }

  /** The authentication step: tests a method now (OIDC: reads the discovery document). */
  @PostMapping("/login-methods/{slug}/test")
  LoginMethodTestResponse testLoginMethod(@PathVariable String slug) {
    return LoginMethodTestResponse.of(loginMethods.test(slug));
  }

  /** The authentication step, read: the allowed domains and the verification setting. */
  @GetMapping("/authentication")
  AuthenticationResponse authentication() {
    return AuthenticationResponse.of(registration.current(), localAccountsOn());
  }

  /**
   * The authentication step: the allowed domains (empty: any) and whether local accounts need a
   * confirmed address (needs mail on). A field left out stays. Once the first account exists, a
   * change that would stop it signing in is refused.
   */
  @PutMapping("/authentication")
  AuthenticationResponse setAuthentication(@RequestBody AuthenticationRequest body) {
    setup.requireStepOpen(SetupStep.AUTHENTICATION);
    AllowedDomains domains;

    try {
      domains = body.allowedDomains() == null ? null : AllowedDomains.of(body.allowedDomains());
    } catch (IllegalArgumentException e) {
      throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
    }

    Optional<Long> caller = caller();

    // Domains touch provider logins only and the verification local accounts only (they never
    // link), so checking each against the rules in force covers both changes together.
    if (caller.isPresent() && domains != null) {
      guard.checkDomains(caller.get(), domains);
    }

    if (caller.isPresent() && Boolean.TRUE.equals(body.localEmailVerification())) {
      guard.checkLocalEmailVerification(caller.get(), true);
    }

    if (domains != null) {
      registration.set(null, domains);
    }

    if (body.localEmailVerification() != null) {
      registration.setLocalEmailVerification(body.localEmailVerification());
    }

    return authentication();
  }

  /** The registration step, read. */
  @GetMapping("/registration")
  RegistrationResponse registration() {
    return RegistrationResponse.of(registration.current());
  }

  /** The registration step: open or approval. */
  @PutMapping("/registration")
  RegistrationResponse setRegistration(@RequestBody RegistrationRequest body) {
    setup.requireStepOpen(SetupStep.REGISTRATION);

    if (body.mode() == null) {
      throw new RefusedException(
          RefusedException.Reason.INVALID, "mode is needed: open or approval");
    }

    RegistrationMode mode;

    try {
      mode = RegistrationMode.fromId(body.mode());
    } catch (IllegalArgumentException e) {
      throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
    }

    return RegistrationResponse.of(registration.set(mode, null));
  }

  /** The recovery step, read. */
  @GetMapping("/recovery")
  RecoveryResponse recovery() {
    return RecoveryResponse.of(recovery.clearAdminsByDefault());
  }

  /** The recovery step: whether recovery offers to clear the admins by default. */
  @PutMapping("/recovery")
  RecoveryResponse setRecovery(@RequestBody RecoveryRequest body) {
    setup.requireStepOpen(SetupStep.RECOVERY);

    if (body.clearAdminsByDefault() == null) {
      throw new RefusedException(
          RefusedException.Reason.INVALID, "clearAdminsByDefault is needed: true or false");
    }

    recovery.setClearAdminsByDefault(body.clearAdminsByDefault());
    return recovery();
  }

  /** The SMTP step, read; never the password. */
  @GetMapping("/smtp")
  SmtpResponse smtp(HttpServletRequest request) {
    return smtp.view(request);
  }

  /**
   * The SMTP step: mail off (200, the step is done; refused while local accounts need a confirmed
   * address), or new settings (202): a code goes to {@code testTo}, and the step is done when it
   * comes back ({@code POST /api/setup/smtp/confirm}).
   */
  @PutMapping("/smtp")
  ResponseEntity<SmtpResponse> setSmtp(@RequestBody SmtpRequest body, HttpServletRequest request) {
    setup.requireStepOpen(SetupStep.SMTP);
    return smtp.put(body, request);
  }

  /** The SMTP step: the code from the check mail turns mail on. */
  @PostMapping("/smtp/confirm")
  SmtpResponse confirmSmtp(
      @RequestBody SmtpForms.SmtpCodeRequest body, HttpServletRequest request) {
    setup.requireStepOpen(SetupStep.SMTP);
    return smtp.confirm(body, request);
  }

  /**
   * The first account, local: makes the first user, active whatever the registration mode, claims
   * it, and signs this setup session in as it (the session keeps its setup authority). When local
   * accounts need a confirmed address, a link goes out and the step is done once it is used. The
   * other way is to sign in through a method from this session.
   */
  @PostMapping("/first-account")
  ResponseEntity<SetupResponse> firstAccount(
      @RequestBody FirstAccountRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    setup.requireStepOpen(SetupStep.FIRST_ACCOUNT);

    if (setup.firstUserId().isPresent()) {
      throw new SetupException(SetupException.Reason.ALREADY_DONE, "the first account exists");
    }

    if (loginMethods.find(LoginMethod.LOCAL_SLUG).filter(LoginMethod::enabled).isEmpty()) {
      throw new SetupException(
          SetupException.Reason.INVALID,
          "local accounts are off: turn them on in the authentication step, or sign in through a"
              + " login method");
    }

    Optional<String> email = addresses.forNewAccount(body.email());
    AppUser user =
        signIns.registerLocal(
            body.userName(), body.password(), body.name(), SignInMode.FIRST_ACCOUNT);
    email.ifPresent(e -> addresses.sendConfirmation(user.id(), e));
    Sessions.signIn(user, SignInMode.FIRST_ACCOUNT, request, response, contexts);
    return ResponseEntity.status(HttpStatus.CREATED).body(status());
  }

  /**
   * Ends setup mode, once every step before the cluster step is done: the setup token is void and
   * the wizard's steps close. This session stays signed in as the first account, which then adds
   * the first cluster through {@code /api/clusters}; nobody else signs in until it has.
   */
  @PostMapping("/finish")
  SetupResponse finish() {
    setup.requireStepOpen(SetupStep.CLUSTER);
    setup.endSetupMode(firstAccount());
    return status();
  }

  /**
   * The signed-in user of this setup session: the first account, once claimed (the filter lets no
   * one else through); empty before.
   */
  private static Optional<Long> caller() {
    return SessionUser.of(SecurityContextHolder.getContext().getAuthentication())
        .map(SessionUser::id);
  }

  private boolean localAccountsOn() {
    return loginMethods.find(LoginMethod.LOCAL_SLUG).map(LoginMethod::enabled).orElse(false);
  }

  /** The signed-in first account of this setup session; 409 {@code state} when not signed in. */
  private static long firstAccount() {
    Authentication current = SecurityContextHolder.getContext().getAuthentication();
    Optional<SessionUser> user = SessionUser.of(current);

    if (user.isEmpty() || !Sessions.has(current, Authorities.USER)) {
      throw new RefusedException(
          RefusedException.Reason.STATE,
          "sign in as the first account in this setup session first");
    }

    return user.get().id();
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

  private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
    return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
  }
}
