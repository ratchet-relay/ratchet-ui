package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.auth.LoginMethodRequest;
import com.ratchetrelay.ui.dto.auth.LoginMethodResponse;
import com.ratchetrelay.ui.dto.auth.LoginMethodTestResponse;
import com.ratchetrelay.ui.dto.mail.SmtpRequest;
import com.ratchetrelay.ui.dto.mail.SmtpResponse;
import com.ratchetrelay.ui.dto.setup.AuthenticationRequest;
import com.ratchetrelay.ui.dto.setup.AuthenticationResponse;
import com.ratchetrelay.ui.dto.setup.ConfigFileResponse;
import com.ratchetrelay.ui.dto.setup.DatabaseStepResponse;
import com.ratchetrelay.ui.dto.setup.DatabaseVariablesRequest;
import com.ratchetrelay.ui.dto.setup.FirstAccountRequest;
import com.ratchetrelay.ui.dto.setup.MasterKeyRequest;
import com.ratchetrelay.ui.dto.setup.MasterKeyStepResponse;
import com.ratchetrelay.ui.dto.setup.MasterKeyVariableRequest;
import com.ratchetrelay.ui.dto.setup.PublicUrlRequest;
import com.ratchetrelay.ui.dto.setup.PublicUrlResponse;
import com.ratchetrelay.ui.dto.setup.RecoveryRequest;
import com.ratchetrelay.ui.dto.setup.RecoveryResponse;
import com.ratchetrelay.ui.dto.setup.RegistrationRequest;
import com.ratchetrelay.ui.dto.setup.RegistrationResponse;
import com.ratchetrelay.ui.dto.setup.SetupResponse;
import com.ratchetrelay.ui.dto.setup.SetupTokenRequest;
import com.ratchetrelay.ui.dto.setup.TlsStepResponse;
import com.ratchetrelay.ui.dto.setup.TlsVariablesRequest;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SetupException;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodChange;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.setup.SetupStep;
import com.ratchetrelay.ui.model.setup.TlsStep;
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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Setup", description = "The installation wizard (setup mode).")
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
  @Operation(
      summary = "Where setup stands",
      description = "Open: the mode (`setup`, `cluster`, `done`), the steps in order and the next.")
  @ApiResponse(responseCode = "200", description = "The setup state.")
  SetupResponse status() {
    return SetupResponse.of(
        setup.status(Sessions.hasSetup(SecurityContextHolder.getContext().getAuthentication())));
  }

  /** Step 1: the token from the log opens a setup session. */
  @PostMapping("/session")
  @Operation(summary = "Open a setup session with the token from the log")
  @ApiResponse(responseCode = "204", description = "The setup session is open.")
  @ApiResponse(responseCode = "401", description = "`invalid`: the token is wrong.")
  @ApiResponse(responseCode = "409", description = "`state`: setup is finished.")
  @ApiResponse(
      responseCode = "429",
      description = "`limited`: too many wrong tokens; wait a minute.")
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
            HttpStatus.UNAUTHORIZED,
            "the setup token is wrong; it is in the server log",
            RefusedException.Reason.INVALID);
      }
      case LIMITED -> {
        return problem(
            HttpStatus.TOO_MANY_REQUESTS,
            "too many wrong setup tokens; wait a minute",
            RefusedException.Reason.LIMITED);
      }
      default -> {
        return problem(HttpStatus.CONFLICT, "setup is finished", RefusedException.Reason.STATE);
      }
    }
  }

  /** The public URL step, read. */
  @GetMapping("/public-url")
  @Operation(summary = "The public URL step: the URL")
  @ApiResponse(responseCode = "200", description = "The URL, or nulls when not set.")
  PublicUrlResponse publicUrl() {
    return setup
        .publicUrl()
        .map(url -> PublicUrlResponse.of(url, setup.publicUrlWarnings(url)))
        .orElse(PublicUrlResponse.NONE);
  }

  /** The public URL step: open once the master key is bound, until the first account exists. */
  @PutMapping("/public-url")
  @Operation(
      summary = "The public URL step: set the URL",
      description = "OAuth redirect URIs and the passkeys' relying party come from it.")
  @ApiResponse(
      responseCode = "200",
      description = "The URL set; `warnings`: `notInCertificate` (taken anyway).")
  @ApiResponse(responseCode = "400", description = "`invalid`: not a usable URL.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`outOfOrder`: the master key is not bound; `alreadyDone`: the first account exists, or"
              + " setup finished; `preset`: a property sets it.")
  PublicUrlResponse setPublicUrl(@RequestBody PublicUrlRequest body) {
    PublicUrl url = setup.setPublicUrl(body.url());
    return PublicUrlResponse.of(url, setup.publicUrlWarnings(url));
  }

  /** The TLS step: the choice, the variables, the port, the certificate. */
  @GetMapping("/tls")
  @Operation(
      summary = "The TLS step: the choice, its variables, the port and the certificate",
      description =
          "Answers over plain HTTP before HTTPS is on. While `switchState` is `switching`, plain"
              + " HTTP stops answering once HTTPS is on: then open `httpsUrl`.")
  @ApiResponse(responseCode = "200", description = "The step (never a value).")
  TlsStepResponse tls(HttpServletRequest request) {
    return TlsStepResponse.of(setup.tls(), request);
  }

  /**
   * The TLS step's HTTPS choice: checks the certificate and key the named variables hold, writes
   * the config file, and switches the running app to HTTPS within seconds.
   */
  @PostMapping("/tls")
  @Operation(
      summary = "The TLS step: serve HTTPS from the named variables",
      description =
          "Checks the certificate and key, names them (and the port) in the config file, then"
              + " switches the running app to HTTPS on that port within seconds: every session"
              + " ends and the log prints a new setup token. No restart. A new port is reachable"
              + " only where it is published (a container publishes only the ports it maps).")
  @ApiResponse(responseCode = "200", description = "Checked; the switch follows (`switching`).")
  @ApiResponse(
      responseCode = "400",
      description =
          "`invalidName`: not a variable name; `notSet`: a variable holds nothing (the detail"
              + " names which); `invalidKey`: no usable private key; `invalidPort`: not 1 to"
              + " 65535, or the management port.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`alreadyDone`: on HTTPS or switching, or setup mode ended; `preset`: TLS, or another"
              + " port, is set above the config file.")
  @ApiResponse(
      responseCode = "422",
      description =
          "`certificateInvalid`: no certificate; `keyMismatch`: the key is not the"
              + " certificate's; `certificateExpired`; `notYetValid`.")
  TlsStepResponse useHttps(@RequestBody TlsVariablesRequest body, HttpServletRequest request) {
    TlsStep step = setup.useHttps(body.certificateVariable(), body.keyVariable(), body.port());
    return TlsStepResponse.of(step, request);
  }

  /** The TLS step's other choice: HTTPS ends before this app, or nowhere; it stays on HTTP. */
  @PostMapping("/tls/http")
  @Operation(
      summary = "The TLS step: stay on plain HTTP",
      description =
          "HTTPS ends before this app (a proxy or load balancer), or nowhere. Written to the"
              + " config file; the public URL still needs https (http only for localhost).")
  @ApiResponse(responseCode = "200", description = "Chosen.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`alreadyDone`: on HTTPS or switching, or setup mode ended; `preset`: TLS is set above"
              + " the config file.")
  TlsStepResponse useHttp(HttpServletRequest request) {
    return TlsStepResponse.of(setup.useHttp(), request);
  }

  /** The database step: the variables, and the database once open. */
  @GetMapping("/database")
  @Operation(summary = "The database step: its variables, and the database once open")
  @ApiResponse(responseCode = "200", description = "The variables (never a value).")
  DatabaseStepResponse database() {
    return DatabaseStepResponse.of(setup.database());
  }

  /** The database step: names the variables, opens the database and writes the config file. */
  @PostMapping("/database")
  @Operation(
      summary = "The database step: name the variables and open the database",
      description =
          "Reads the named variables, connects, checks PostgreSQL 14 or later and the right to"
              + " create tables, runs the migrations, and names the variables in the config"
              + " file.")
  @ApiResponse(responseCode = "200", description = "The database is open.")
  @ApiResponse(
      responseCode = "400",
      description =
          "`invalidName`: not a variable name; `notSet`: a variable holds nothing (the detail"
              + " names it); `invalid`: the URL or the password's file cannot be used.")
  @ApiResponse(
      responseCode = "409",
      description = "`alreadyDone`: the database is open; `outOfOrder`: no setup session.")
  @ApiResponse(
      responseCode = "422",
      description =
          "`databaseUnreachable`, `databaseAuthFailed`, `databaseNotFound`, `databaseTooOld`,"
              + " `cannotCreateTables`, `migrationFailed`, `databaseError`: why it cannot be"
              + " opened (never the password).")
  DatabaseStepResponse setDatabase(@RequestBody DatabaseVariablesRequest body) {
    return DatabaseStepResponse.of(setup.setDatabase(body.url(), body.username(), body.password()));
  }

  /** The master key step: the variable, the key's id once loaded, the warning. */
  @GetMapping("/master-key")
  @Operation(summary = "The master key step: its variable, the key's id and the warning")
  @ApiResponse(responseCode = "200", description = "The master key, never its value.")
  MasterKeyStepResponse masterKey() {
    return MasterKeyStepResponse.of(setup.masterKey());
  }

  /** The master key step: names the variable holding the key and loads it. */
  @PostMapping("/master-key")
  @Operation(
      summary = "The master key step: name the variable holding the key",
      description = "The key is loaded and checked, not bound yet.")
  @ApiResponse(responseCode = "200", description = "The key's id.")
  @ApiResponse(
      responseCode = "400",
      description =
          "`invalidName`: not a variable name; `notSet`: it holds nothing; `invalidKey`: not"
              + " base64 of 32 bytes, or its file cannot be used.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`outOfOrder`: the database is not open; `alreadyDone`: the key is bound, or setup"
              + " finished.")
  MasterKeyStepResponse useMasterKey(@RequestBody MasterKeyVariableRequest body) {
    return MasterKeyStepResponse.of(setup.useMasterKey(body.variable()));
  }

  /** The master key step: the installer confirms a copy is kept; the key is then bound. */
  @PutMapping("/master-key")
  @Operation(
      summary = "The master key step: confirm a copy of the key is kept",
      description = "The key is then bound to the install, and the config file names its variable.")
  @ApiResponse(responseCode = "200", description = "The setup state after the step.")
  @ApiResponse(responseCode = "400", description = "`invalid`: `keyStored` must be true.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`outOfOrder`: the database is not open or no key is loaded; `alreadyDone`: setup"
              + " finished.")
  SetupResponse confirmMasterKey(@RequestBody MasterKeyRequest body) {
    setup.confirmMasterKey(Boolean.TRUE.equals(body.keyStored()));
    return status();
  }

  /** The config file: where it is, whether written, its text (to deploy by hand when not). */
  @GetMapping("/config-file")
  @Operation(
      summary = "The config file the wizard writes",
      description =
          "Variable names, the port and the TLS choice; never a secret. Not written (a read-only"
              + " folder): deploy it there. `deployed` reads the file again each time.")
  @ApiResponse(responseCode = "200", description = "The config file.")
  ConfigFileResponse configFile() {
    return ConfigFileResponse.of(setup.configFile());
  }

  /** The authentication step: the login methods, presets included; never a client secret. */
  @GetMapping("/login-methods")
  @Operation(
      summary = "The login methods",
      description = "Presets included; never a client secret.")
  @ApiResponse(responseCode = "200", description = "The methods.")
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
  @Operation(
      summary = "Add a login method",
      description = "OIDC: the issuer's discovery document must be readable.")
  @ApiResponse(responseCode = "201", description = "Added.")
  @ApiResponse(responseCode = "400", description = "`invalid`: the kind, slug or fields.")
  @ApiResponse(
      responseCode = "409",
      description = "`exists`: the slug is taken; `outOfOrder`; `alreadyDone`.")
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
  @Operation(
      summary = "Change a stored login method",
      description = "A client secret left out stays.")
  @ApiResponse(responseCode = "200", description = "The method changed.")
  @ApiResponse(responseCode = "400", description = "`invalid`.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such method.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`preset`: a property sets it; `locksYouOut`: the first account's last"
              + " method; `lastMethod`; `outOfOrder`; `alreadyDone`.")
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
  @Operation(summary = "Delete a stored login method")
  @ApiResponse(responseCode = "204", description = "Deleted.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such method.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`preset`; `locksYouOut`: the first account's last method; `lastMethod`;"
              + " `outOfOrder`; `alreadyDone`.")
  ResponseEntity<Void> deleteLoginMethod(@PathVariable String slug) {
    setup.requireStepOpen(SetupStep.AUTHENTICATION);
    caller().ifPresent(id -> guard.checkMethod(id, slug, false));
    loginMethods.delete(slug);
    return ResponseEntity.noContent().build();
  }

  /** The authentication step: tests a method now (OIDC: reads the discovery document). */
  @PostMapping("/login-methods/{slug}/test")
  @Operation(
      summary = "Test a login method now",
      description = "OIDC: reads the issuer's discovery document.")
  @ApiResponse(responseCode = "200", description = "Whether it works, and why not.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such method.")
  LoginMethodTestResponse testLoginMethod(@PathVariable String slug) {
    return LoginMethodTestResponse.of(loginMethods.test(slug));
  }

  /** The authentication step, read: the allowed domains and the verification setting. */
  @GetMapping("/authentication")
  @Operation(summary = "The allowed domains and local e-mail verification")
  @ApiResponse(responseCode = "200", description = "The settings and where each comes from.")
  AuthenticationResponse authentication() {
    return AuthenticationResponse.of(registration.current(), localAccountsOn());
  }

  /**
   * The authentication step: the allowed domains (empty: any) and whether local accounts need a
   * confirmed address (needs mail on). A field left out stays. Once the first account exists, a
   * change that would stop it signing in is refused.
   */
  @PutMapping("/authentication")
  @Operation(
      summary = "Set the allowed domains and local e-mail verification",
      description = "A field left out stays; empty domains allow any.")
  @ApiResponse(responseCode = "200", description = "The settings now.")
  @ApiResponse(responseCode = "400", description = "`invalid`: a domain.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`locksYouOut`: the first account could not sign in; `preset`;"
              + " `state`: verification needs mail on; `outOfOrder`; `alreadyDone`.")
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
  @Operation(summary = "The registration mode")
  @ApiResponse(responseCode = "200", description = "Open or approval.")
  RegistrationResponse registration() {
    return RegistrationResponse.of(registration.current());
  }

  /** The registration step: open or approval. */
  @PutMapping("/registration")
  @Operation(summary = "Set the registration mode (open or approval)")
  @ApiResponse(responseCode = "200", description = "The mode set.")
  @ApiResponse(responseCode = "400", description = "`invalid`: the mode.")
  @ApiResponse(
      responseCode = "409",
      description = "`preset`; `outOfOrder`: an earlier step is not done; `alreadyDone`.")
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
  @Operation(summary = "Whether recovery offers to clear the admins by default")
  @ApiResponse(responseCode = "200", description = "The recovery setting.")
  RecoveryResponse recovery() {
    return RecoveryResponse.of(recovery.clearAdminsByDefault());
  }

  /** The recovery step: whether recovery offers to clear the admins by default. */
  @PutMapping("/recovery")
  @Operation(summary = "Set whether recovery offers to clear the admins by default")
  @ApiResponse(responseCode = "200", description = "The setting now.")
  @ApiResponse(responseCode = "400", description = "`invalid`: `clearAdminsByDefault` is needed.")
  @ApiResponse(
      responseCode = "409",
      description = "`preset`; `outOfOrder`: an earlier step is not done; `alreadyDone`.")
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
  @Operation(summary = "The SMTP step's settings", description = "Never the password.")
  @ApiResponse(responseCode = "200", description = "The settings, and any waiting for a code.")
  SmtpResponse smtp(HttpServletRequest request) {
    return smtp.view(request);
  }

  /**
   * The SMTP step: mail off (200, the step is done; refused while local accounts need a confirmed
   * address), or new settings (202): a code goes to {@code testTo}, and the step is done when it
   * comes back ({@code POST /api/setup/smtp/confirm}).
   */
  @PutMapping("/smtp")
  @Operation(
      summary = "Turn mail off, or try new SMTP settings",
      description =
          "On: a code goes to `testTo`; the settings count once it comes back through"
              + " `POST /api/setup/smtp/confirm`.")
  @ApiResponse(responseCode = "200", description = "Mail is off; the step is done.")
  @ApiResponse(
      responseCode = "202",
      description = "A code went out with the new settings.",
      content = @Content(schema = @Schema(implementation = SmtpResponse.class)))
  @ApiResponse(responseCode = "400", description = "`invalid`.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`preset`; `state`: local accounts need a confirmed address, so mail stays;"
              + " `outOfOrder`; `alreadyDone`.")
  @ApiResponse(
      responseCode = "502",
      description = "`smtpFailed`: the server could not be reached or refused (`smtpReply`).")
  ResponseEntity<SmtpResponse> setSmtp(@RequestBody SmtpRequest body, HttpServletRequest request) {
    setup.requireStepOpen(SetupStep.SMTP);
    return smtp.put(body, request);
  }

  /** The SMTP step: the code from the check mail turns mail on. */
  @PostMapping("/smtp/confirm")
  @Operation(summary = "Turn mail on with the code from the check mail")
  @ApiResponse(responseCode = "200", description = "Mail is on.")
  @ApiResponse(responseCode = "400", description = "`codeWrong`.")
  @ApiResponse(responseCode = "409", description = "`state`: no settings wait for a code.")
  @ApiResponse(responseCode = "429", description = "`limited`: too many wrong codes.")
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
  @Operation(
      summary = "Make the first account (local)",
      description =
          "Active whatever the registration mode; this setup session signs in as it."
              + " The other way is to sign in through a method from this session.")
  @ApiResponse(responseCode = "201", description = "Made and signed in; the setup state.")
  @ApiResponse(
      responseCode = "400",
      description = "`invalid`: the fields, or local accounts are off.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`alreadyDone`: the first account exists; `exists`: the user name;" + " `outOfOrder`.")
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
  @Operation(
      summary = "End setup mode",
      description =
          "Once every step before the cluster step is done; the first account then"
              + " adds the first cluster through `/api/clusters`.")
  @ApiResponse(responseCode = "200", description = "The setup state (mode `cluster`).")
  @ApiResponse(
      responseCode = "409",
      description =
          "`state`: sign in as the first account first; `outOfOrder`; `alreadyDone`;"
              + " `configFileNotDeployed`: the config file on disk does not hold what the wizard"
              + " took (deploy it, or the next start forgets it).")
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

  private static ResponseEntity<ProblemDetail> problem(
      HttpStatus status, String detail, RefusedException.Reason reason) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setProperty("reason", reason.id());
    return ResponseEntity.status(status).body(problem);
  }
}
