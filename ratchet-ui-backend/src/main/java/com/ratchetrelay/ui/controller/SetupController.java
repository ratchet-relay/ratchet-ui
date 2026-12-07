package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.auth.LoginMethodRequest;
import com.ratchetrelay.ui.dto.auth.LoginMethodResponse;
import com.ratchetrelay.ui.dto.auth.LoginMethodTestResponse;
import com.ratchetrelay.ui.dto.certificate.CertificateRequest;
import com.ratchetrelay.ui.dto.certificate.EnrollmentChallengeResponse;
import com.ratchetrelay.ui.dto.cluster.ClusterRequest;
import com.ratchetrelay.ui.dto.cluster.ClusterResponse;
import com.ratchetrelay.ui.dto.issuer.IssuerChainRequest;
import com.ratchetrelay.ui.dto.issuer.IssuerResponse;
import com.ratchetrelay.ui.dto.mail.SmtpRequest;
import com.ratchetrelay.ui.dto.mail.SmtpResponse;
import com.ratchetrelay.ui.dto.setup.AuthenticationRequest;
import com.ratchetrelay.ui.dto.setup.AuthenticationResponse;
import com.ratchetrelay.ui.dto.setup.DatabaseResponse;
import com.ratchetrelay.ui.dto.setup.FirstAccountRequest;
import com.ratchetrelay.ui.dto.setup.FirstClusterRequest;
import com.ratchetrelay.ui.dto.setup.FirstClusterResponse;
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
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.certificate.StoredUpload;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.setting.AccessSetting;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.setup.SetupStep;
import com.ratchetrelay.ui.model.setup.TokenCheck;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import com.ratchetrelay.ui.security.Authorities;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.ClusterService;
import com.ratchetrelay.ui.service.EmailAddressService;
import com.ratchetrelay.ui.service.EnrollmentService;
import com.ratchetrelay.ui.service.IssuerService;
import com.ratchetrelay.ui.service.LockoutGuardService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.MailSettingService;
import com.ratchetrelay.ui.service.MailSetupService;
import com.ratchetrelay.ui.service.RecoverySettingService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.SignInService;
import com.ratchetrelay.ui.support.SmtpForms;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
 * The wizard's REST API (setup mode only). Once the first account is claimed, only a setup session
 * signed in as it reaches these routes ({@link com.ratchetrelay.ui.security.SetupModeFilter}), and
 * a change that would stop it signing in is refused ({@link LockoutGuardService}).
 */
@RestController
@RequestMapping("/api/setup")
public class SetupController {

    private static final String FIRST_CLUSTER_REQUIRES =
            "an ACL rule with admin on * for your certificate's SPIFFE ID: "
                    + "rr_acl create-principal --grant='*:all'. In mode issued, the operator"
                    + " first signs the UI's CSR with the cluster's client CA: rr_certgen"
                    + " intermediate --csr=ratchet-ui-NAME.csr --name=ratchet-ui-NAME"
                    + " --domain=TRUST-DOMAIN, and ratchet-ui-NAME-chain.pem is uploaded";

    /** The largest chain taken, as {@code PUT /api/clusters/{id}/issuer}. */
    private static final int MAX_CHAIN = 64 * 1024;

    private final SetupService setup;
    private final SecurityContextRepository contexts;
    private final LoginMethodService loginMethods;
    private final RegistrationSettingService registration;
    private final RecoverySettingService recovery;
    private final SignInService signIns;
    private final SmtpForms smtp;
    private final EmailAddressService addresses;
    private final ClusterService clusters;
    private final IssuerService issuers;
    private final EnrollmentService enrollments;
    private final AccessSettingService accessSettings;
    private final RightsService rights;
    private final LockoutGuardService guard;
    private final Clock clock;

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
            ClusterService clusters,
            IssuerService issuers,
            EnrollmentService enrollments,
            AccessSettingService accessSettings,
            RightsService rights,
            LockoutGuardService guard,
            Clock clock) {
        this.guard = guard;
        this.clusters = clusters;
        this.issuers = issuers;
        this.enrollments = enrollments;
        this.accessSettings = accessSettings;
        this.rights = rights;
        this.clock = clock;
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
                setup.status(
                        Sessions.hasSetup(SecurityContextHolder.getContext().getAuthentication())));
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
                                "setup",
                                null,
                                List.of(new SimpleGrantedAuthority(Authorities.SETUP))));
                SecurityContextHolder.setContext(context);
                contexts.saveContext(context, request, response);
                return ResponseEntity.noContent().build();
            }
            case REFUSED -> {
                return problem(
                        HttpStatus.UNAUTHORIZED,
                        "the setup token is wrong; it is in the server log");
            }
            case LIMITED -> {
                return problem(
                        HttpStatus.TOO_MANY_REQUESTS, "too many wrong setup tokens; wait a minute");
            }
            default -> {
                return problem(HttpStatus.CONFLICT, "setup is finished");
            }
        }
    }

    /** Step 2, read. */
    @GetMapping("/public-url")
    PublicUrlResponse publicUrl() {
        return setup.publicUrl()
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
     * The authentication step: adds a method. OIDC: the issuer's discovery document must be
     * readable.
     */
    @PostMapping("/login-methods")
    ResponseEntity<LoginMethodResponse> addLoginMethod(@RequestBody LoginMethodRequest body) {
        setup.requireStepOpen(SetupStep.AUTHENTICATION);

        if (body.kind() == null) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "kind is needed: oidc, github or local");
        }

        LoginMethod created =
                loginMethods.create(
                        body.change().kind(kind(body.kind())).slug(body.slug()).build());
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
            domains =
                    body.allowedDomains() == null ? null : AllowedDomains.of(body.allowedDomains());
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
                    RefusedException.Reason.INVALID,
                    "clearAdminsByDefault is needed: true or false");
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
    ResponseEntity<SmtpResponse> setSmtp(
            @RequestBody SmtpRequest body, HttpServletRequest request) {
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
            throw new SetupException(
                    SetupException.Reason.ALREADY_DONE, "the first account exists");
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
        Sessions.signIn(user, request, response, contexts);
        return ResponseEntity.status(HttpStatus.CREATED).body(status());
    }

    /**
     * The cluster step, read: where it stands, from the database (a restart finds a pending
     * cluster), and what the cluster must hold first. The pending cluster and its issuer (the CSR
     * and the operator's command) are shown to the first account only.
     */
    @GetMapping("/first-cluster")
    FirstClusterResponse firstCluster() {
        if (setup.isDone()) {
            return new FirstClusterResponse("done", FIRST_CLUSTER_REQUIRES, null, null);
        }

        Optional<Cluster> pending = setup.pendingFirstCluster();

        if (pending.isEmpty()) {
            return new FirstClusterResponse("todo", FIRST_CLUSTER_REQUIRES, null, null);
        }

        Cluster c = pending.get();
        String state = issuers.active(c.id()).isPresent() ? "enroll" : "issuer";
        Optional<SessionUser> user =
                SessionUser.of(SecurityContextHolder.getContext().getAuthentication());

        if (user.isEmpty() || !c.createdBy().map(id -> id == user.get().id()).orElse(false)) {
            return new FirstClusterResponse(state, FIRST_CLUSTER_REQUIRES, null, null);
        }

        return new FirstClusterResponse(
                state,
                FIRST_CLUSTER_REQUIRES,
                view(c),
                IssuerResponse.of(issuers.status(user.get().id(), false, c.id())));
    }

    /**
     * The cluster step: the first cluster. Mode {@code uploaded}: with the first user's certificate
     * for it, which must prove admin on {@code *} there (as {@code POST /api/clusters}); the
     * cluster, the certificate and the end of setup are saved in one transaction; a refusal saves
     * nothing. This session leaves setup at its next request and is then an admin. Mode {@code
     * issued}: the cluster is saved pending with a waiting issuer key and CSR (201 with the step's
     * state), and {@code sessionCertMinutes} is stored as an admin's value of the setting; the
     * operator signs the CSR, then {@code PUT /first-cluster/issuer} and the enrollment finish the
     * step.
     */
    @PostMapping("/first-cluster")
    ResponseEntity<?> addFirstCluster(
            @RequestBody FirstClusterRequest body, HttpServletRequest request) {
        setup.requireStepOpen(SetupStep.CLUSTER);
        long userId = firstAccount();

        if (setup.pendingFirstCluster().isPresent()) {
            throw new RefusedException(
                    RefusedException.Reason.STATE,
                    "a first cluster in mode issued is pending: finish it, or remove it first"
                            + " (DELETE /api/setup/first-cluster)");
        }

        ClusterRequest cluster = body.cluster();

        if (cluster.clusterMode() == ClusterMode.ISSUED) {
            return addIssued(userId, body, request);
        }

        clusters.create(
                userId,
                request.getSession().getId(),
                cluster.clusterMode(),
                cluster.definition(),
                cluster.upload(),
                saved -> setup.finishSetup(userId, saved.id()));
        return ResponseEntity.status(HttpStatus.CREATED).body(status());
    }

    /**
     * The cluster step in mode issued: the operator's signed chain for the pending cluster's key.
     */
    @PutMapping("/first-cluster/issuer")
    FirstClusterResponse uploadFirstIssuer(
            @RequestBody IssuerChainRequest body, HttpServletRequest request) {
        setup.requireStepOpen(SetupStep.CLUSTER);
        long userId = firstAccount();
        Cluster c = pendingFirstCluster();

        if (body.chain() == null || body.chain().isBlank()) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID,
                    "chain: the signed chain is needed (NAME-chain.pem)");
        }

        if (body.chain().length() > MAX_CHAIN) {
            throw new RefusedException(RefusedException.Reason.INVALID, "chain: at most 64 KiB");
        }

        IssuerResponse issuer =
                IssuerResponse.of(
                        issuers.upload(
                                userId, request.getSession().getId(), false, c.id(), body.chain()));
        return new FirstClusterResponse("enroll", FIRST_CLUSTER_REQUIRES, view(c), issuer);
    }

    /** The cluster step in mode issued: a challenge for the first user's enrollment. */
    @PostMapping("/first-cluster/challenge")
    ResponseEntity<EnrollmentChallengeResponse> firstClusterChallenge(HttpServletRequest request) {
        setup.requireStepOpen(SetupStep.CLUSTER);
        long userId = firstAccount();
        Cluster c = pendingFirstCluster();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        EnrollmentChallengeResponse.of(
                                enrollments.challenge(
                                        userId, request.getSession().getId(), c.id())));
    }

    /**
     * The cluster step in mode issued, its end: the first user's enrollment, which must prove admin
     * on {@code *}. The enrollment, the cluster's activation and the end of setup are saved in one
     * transaction; a refusal saves nothing and the step stays at {@code enroll}. This session
     * leaves setup at its next request and is then an admin.
     */
    @PutMapping("/first-cluster/certificate")
    ResponseEntity<SetupResponse> enrollFirstCluster(
            @RequestBody CertificateRequest body, HttpServletRequest request) {
        setup.requireStepOpen(SetupStep.CLUSTER);
        long userId = firstAccount();
        Cluster c = pendingFirstCluster();
        CertificateUpload upload = body.toUpload();

        if (upload.format() != CertificateUpload.Format.ENROLLMENT) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID,
                    "this cluster issues certificates: enroll yours (format enrollment) with a"
                            + " challenge signed by your key");
        }

        String sessionId = request.getSession().getId();
        StoredUpload stored =
                enrollments.enroll(
                        userId,
                        sessionId,
                        c.id(),
                        upload,
                        activated -> setup.finishSetup(userId, activated.id()));
        rights.remember(userId, sessionId, stored.rights());
        return ResponseEntity.status(HttpStatus.CREATED).body(status());
    }

    /**
     * The cluster step in mode issued: removes the pending cluster and its issuer, to start over or
     * to choose mode uploaded. No connection.
     */
    @DeleteMapping("/first-cluster")
    ResponseEntity<Void> removeFirstCluster(HttpServletRequest request) {
        setup.requireStepOpen(SetupStep.CLUSTER);
        long userId = firstAccount();
        Cluster c = pendingFirstCluster();
        clusters.delete(userId, request.getSession().getId(), false, c.id());
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<FirstClusterResponse> addIssued(
            long userId, FirstClusterRequest body, HttpServletRequest request) {
        ClusterRequest cluster = body.cluster();

        if (cluster.certificate() != null) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID,
                    "certificate: a cluster in mode issued takes none; you enroll once its"
                            + " issuer is signed");
        }

        Long minutes = body.sessionCertMinutes();
        AccessSetting setting = AccessSetting.SESSION_CERT_MINUTES;

        // Checked before anything is saved: a refusal saves nothing.
        if (minutes != null && !setting.allows(minutes)) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, setting.field() + " is " + setting.range());
        }

        Cluster pending =
                clusters.createIssued(userId, request.getSession().getId(), cluster.definition());

        if (minutes != null) {
            accessSettings.change(Map.of(setting, minutes));
        }

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        new FirstClusterResponse(
                                "issuer",
                                FIRST_CLUSTER_REQUIRES,
                                view(pending),
                                IssuerResponse.of(issuers.status(userId, false, pending.id()))));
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

    /** The signed-in first account of this setup session. */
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

    /** The cluster step's pending cluster in mode issued. */
    private Cluster pendingFirstCluster() {
        return setup.pendingFirstCluster()
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.STATE,
                                "no first cluster in mode issued is pending: add one first"
                                        + " (POST /api/setup/first-cluster with mode issued)"));
    }

    private ClusterResponse view(Cluster c) {
        return ClusterResponse.of(
                c,
                ClusterResponse.IssuerSummary.of(
                        c, issuers.active(c.id()).orElse(null), clock.instant()));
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
