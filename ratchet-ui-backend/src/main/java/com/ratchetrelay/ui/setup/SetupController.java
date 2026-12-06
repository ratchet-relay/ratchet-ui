package com.ratchetrelay.ui.setup;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.auth.Authorities;
import com.ratchetrelay.ui.auth.LoginMethod;
import com.ratchetrelay.ui.auth.LoginMethodChange;
import com.ratchetrelay.ui.auth.LoginMethodKind;
import com.ratchetrelay.ui.auth.LoginMethodRequest;
import com.ratchetrelay.ui.auth.LoginMethodTestView;
import com.ratchetrelay.ui.auth.LoginMethodView;
import com.ratchetrelay.ui.auth.LoginMethods;
import com.ratchetrelay.ui.auth.SessionUser;
import com.ratchetrelay.ui.auth.Sessions;
import com.ratchetrelay.ui.cluster.ClusterController;
import com.ratchetrelay.ui.cluster.Clusters;
import com.ratchetrelay.ui.mail.MailSettings;
import com.ratchetrelay.ui.mail.MailSetup;
import com.ratchetrelay.ui.mail.SmtpForms;
import com.ratchetrelay.ui.mail.SmtpRequest;
import com.ratchetrelay.ui.mail.SmtpView;
import com.ratchetrelay.ui.store.DatabaseConfig;
import com.ratchetrelay.ui.store.DatabaseKind;
import com.ratchetrelay.ui.store.DatabaseProbe;
import com.ratchetrelay.ui.store.UserRepository;
import com.ratchetrelay.ui.user.AllowedDomains;
import com.ratchetrelay.ui.user.AppUser;
import com.ratchetrelay.ui.user.EmailAddresses;
import com.ratchetrelay.ui.user.Registration;
import com.ratchetrelay.ui.user.RegistrationMode;
import com.ratchetrelay.ui.user.RegistrationSettings;
import com.ratchetrelay.ui.user.SignInMode;
import com.ratchetrelay.ui.user.SignIns;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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

/** The wizard's REST API, steps 1 to 10 (setup mode only). */
@RestController
@RequestMapping("/api/setup")
public class SetupController {

    private static final String FIRST_CLUSTER_REQUIRES =
            "an ACL rule with admin on * for your certificate's SPIFFE ID: "
                    + "rr_acl create-principal --grant='*:all'";

    private final SetupService setup;
    private final SecurityContextRepository contexts;
    private final LoginMethods loginMethods;
    private final RegistrationSettings registration;
    private final RecoverySettings recovery;
    private final SignIns signIns;
    private final UserRepository users;
    private final SmtpForms smtp;
    private final EmailAddresses addresses;
    private final Clusters clusters;

    SetupController(
            SetupService setup,
            SecurityContextRepository contexts,
            LoginMethods loginMethods,
            RegistrationSettings registration,
            RecoverySettings recovery,
            SignIns signIns,
            UserRepository users,
            MailSettings mailSettings,
            MailSetup mailSetup,
            EmailAddresses addresses,
            Clusters clusters) {
        this.clusters = clusters;
        this.smtp = new SmtpForms(mailSettings, mailSetup);
        this.addresses = addresses;
        this.setup = setup;
        this.contexts = contexts;
        this.loginMethods = loginMethods;
        this.registration = registration;
        this.recovery = recovery;
        this.signIns = signIns;
        this.users = users;
    }

    /** Where setup stands; open to anyone (no values, no secrets). */
    @GetMapping
    SetupResponse status() {
        return SetupResponse.of(setup.status());
    }

    /** Step 1: the token from the log opens a setup session. */
    @PostMapping("/session")
    ResponseEntity<?> openSession(
            @RequestBody TokenRequest body,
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

    /** Step 3, test only. */
    @PostMapping("/database/test")
    ProbeResponse testDatabase(@RequestBody DatabaseRequest body) {
        return ProbeResponse.of(setup.testDatabase(config(body)));
    }

    /** Step 3. */
    @PutMapping("/database")
    SetupResponse setDatabase(@RequestBody DatabaseRequest body) {
        setup.setDatabase(config(body));
        return SetupResponse.of(setup.status());
    }

    /** Step 4. */
    @PutMapping("/master-key")
    SetupResponse setMasterKey(@RequestBody MasterKeyRequest body) {
        if (body.source() == null) {
            throw new SetupException(
                    SetupException.Reason.INVALID, "source is needed: environment or file");
        }

        setup.setMasterKey(MasterKeyChoice.fromId(body.source()));
        return SetupResponse.of(setup.status());
    }

    /** Step 5: the login methods, presets included; never a client secret. */
    @GetMapping("/login-methods")
    List<LoginMethodView> loginMethods() {
        List<LoginMethodView> out = new ArrayList<>();

        for (LoginMethod m : loginMethods.list()) {
            out.add(view(m));
        }

        return out;
    }

    /** Step 5: adds a method. OIDC: the issuer's discovery document must be readable. */
    @PostMapping("/login-methods")
    ResponseEntity<LoginMethodView> addLoginMethod(@RequestBody LoginMethodRequest body) {
        setup.requireStepOpen(SetupStep.LOGIN_METHODS);

        if (body.kind() == null) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "kind is needed: oidc, github or local");
        }

        LoginMethod created =
                loginMethods.create(
                        body.change().kind(kind(body.kind())).slug(body.slug()).build());
        return ResponseEntity.status(HttpStatus.CREATED).body(view(created));
    }

    /** Step 5: changes a stored method; a client secret left out stays. */
    @PutMapping("/login-methods/{slug}")
    LoginMethodView updateLoginMethod(
            @PathVariable String slug, @RequestBody LoginMethodRequest body) {
        setup.requireStepOpen(SetupStep.LOGIN_METHODS);
        LoginMethodChange.Builder change = body.change().slug(body.slug());

        if (body.kind() != null) {
            change.kind(kind(body.kind()));
        }

        return view(loginMethods.update(slug, change.build()));
    }

    /** Step 5: deletes a stored method. */
    @DeleteMapping("/login-methods/{slug}")
    ResponseEntity<Void> deleteLoginMethod(@PathVariable String slug) {
        setup.requireStepOpen(SetupStep.LOGIN_METHODS);
        loginMethods.delete(slug);
        return ResponseEntity.noContent().build();
    }

    /** Step 5: tests a method now (OIDC: reads the discovery document). */
    @PostMapping("/login-methods/{slug}/test")
    LoginMethodTestView testLoginMethod(@PathVariable String slug) {
        return LoginMethodTestView.of(loginMethods.test(slug));
    }

    /** Step 6, read. */
    @GetMapping("/registration")
    RegistrationResponse registration() {
        return RegistrationResponse.of(registration.current());
    }

    /** Step 6: open or approval, and the allowed domains (empty: any). */
    @PutMapping("/registration")
    RegistrationResponse setRegistration(@RequestBody RegistrationRequest body) {
        setup.requireStepOpen(SetupStep.REGISTRATION);
        RegistrationMode mode;
        AllowedDomains domains;

        try {
            mode = body.mode() == null ? null : RegistrationMode.fromId(body.mode());
            domains =
                    body.allowedDomains() == null ? null : AllowedDomains.of(body.allowedDomains());
        } catch (IllegalArgumentException e) {
            throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
        }

        return RegistrationResponse.of(registration.set(mode, domains));
    }

    /** Step 7, read. */
    @GetMapping("/recovery")
    RecoveryResponse recovery() {
        return new RecoveryResponse(
                recovery.clearAdminsByDefault().orElse(null), recovery.isPreset());
    }

    /** Step 7: whether recovery offers to clear the admins by default. */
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

    /** Step 8, read; never the password. */
    @GetMapping("/smtp")
    SmtpView smtp(HttpServletRequest request) {
        return smtp.view(request);
    }

    /**
     * Step 8: mail off (200, the step is done), or new settings (202): a code goes to {@code
     * testTo}, and the step is done when it comes back ({@code POST /api/setup/smtp/confirm}).
     */
    @PutMapping("/smtp")
    ResponseEntity<SmtpView> setSmtp(@RequestBody SmtpRequest body, HttpServletRequest request) {
        setup.requireStepOpen(SetupStep.SMTP);
        return smtp.put(body, request);
    }

    /** Step 8: the code from the check mail turns mail on. */
    @PostMapping("/smtp/confirm")
    SmtpView confirmSmtp(@RequestBody SmtpForms.SmtpCodeRequest body, HttpServletRequest request) {
        setup.requireStepOpen(SetupStep.SMTP);
        return smtp.confirm(body, request);
    }

    /**
     * Step 9 with a local account: makes the first user, active whatever the registration mode, and
     * signs this setup session in as it (the session keeps its setup authority). The other way is
     * to sign in through a method from this session.
     */
    @PostMapping("/first-account")
    ResponseEntity<SetupResponse> firstAccount(
            @RequestBody FirstAccountRequest body,
            HttpServletRequest request,
            HttpServletResponse response) {
        setup.requireStepOpen(SetupStep.FIRST_ACCOUNT);

        if (users.any()) {
            throw new SetupException(
                    SetupException.Reason.ALREADY_DONE, "the first account exists");
        }

        if (loginMethods.find(LoginMethod.LOCAL_SLUG).filter(LoginMethod::enabled).isEmpty()) {
            throw new SetupException(
                    SetupException.Reason.INVALID,
                    "local accounts are off: turn them on in step 5, or sign in through a login method");
        }

        Optional<String> email = addresses.forNewAccount(body.email());
        AppUser user =
                signIns.registerLocal(
                        body.userName(), body.password(), body.name(), SignInMode.FIRST_ACCOUNT);
        email.ifPresent(e -> addresses.sendConfirmation(user.id(), e));
        Sessions.signIn(user, request, response, contexts);
        return ResponseEntity.status(HttpStatus.CREATED).body(SetupResponse.of(setup.status()));
    }

    /** Step 10, read: whether it is done, and what the cluster must hold first. */
    @GetMapping("/first-cluster")
    FirstClusterResponse firstCluster() {
        return new FirstClusterResponse(
                setup.status().state(SetupStep.FIRST_CLUSTER) == StepState.DONE ? "done" : "todo",
                FIRST_CLUSTER_REQUIRES);
    }

    /**
     * Step 10: the first cluster, with the first user's certificate for it, which must prove admin
     * on {@code *} there (as {@code POST /api/clusters}). The cluster, the certificate and the end
     * of setup are saved in one transaction; a refusal saves nothing. This session leaves setup at
     * its next request and is then an admin.
     */
    @PostMapping("/first-cluster")
    ResponseEntity<SetupResponse> addFirstCluster(
            @RequestBody ClusterController.ClusterRequest body, HttpServletRequest request) {
        setup.requireStepOpen(SetupStep.FIRST_CLUSTER);
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        Optional<SessionUser> user = SessionUser.of(current);

        if (user.isEmpty() || !Sessions.has(current, Authorities.USER)) {
            throw new RefusedException(
                    RefusedException.Reason.STATE,
                    "sign in as the first account (step 9) in this setup session first");
        }

        long userId = user.get().id();
        clusters.create(
                userId,
                request.getSession().getId(),
                body.clusterMode(),
                body.definition(),
                body.upload(),
                saved -> setup.finishSetup(userId, saved.id()));
        return ResponseEntity.status(HttpStatus.CREATED).body(SetupResponse.of(setup.status()));
    }

    private LoginMethodView view(LoginMethod m) {
        return LoginMethodView.of(m, setup.publicUrl().map(PublicUrl::value).orElse(null));
    }

    private static LoginMethodKind kind(String id) {
        try {
            return LoginMethodKind.fromId(id);
        } catch (IllegalArgumentException e) {
            throw new RefusedException(RefusedException.Reason.INVALID, e.getMessage());
        }
    }

    private DatabaseConfig config(DatabaseRequest body) {
        if (body.kind() == null) {
            throw new SetupException(
                    SetupException.Reason.INVALID, "kind is needed: sqlite or postgresql");
        }

        try {
            DatabaseKind kind = DatabaseKind.fromId(body.kind());
            return kind == DatabaseKind.SQLITE
                    ? setup.sqliteInDataDirectory()
                    : DatabaseConfig.postgresql(body.url(), body.username(), body.password());
        } catch (IllegalArgumentException e) {
            throw new SetupException(SetupException.Reason.INVALID, e.getMessage());
        }
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }

    /** Where setup stands. */
    record SetupResponse(String mode, List<StepView> steps, String next) {

        static SetupResponse of(SetupStatus status) {
            List<StepView> steps = new ArrayList<>();

            for (Map.Entry<SetupStep, StepState> e : status.steps().entrySet()) {
                steps.add(
                        new StepView(
                                e.getKey().number(),
                                e.getKey().name(),
                                e.getValue().name().toLowerCase(Locale.ROOT)));
            }

            return new SetupResponse(
                    status.isDone() ? "done" : "setup",
                    steps,
                    status.next().map(Enum::name).orElse(null));
        }
    }

    /** One step. */
    record StepView(int number, String step, String state) {}

    /** Step 1 input. */
    record TokenRequest(String token) {}

    /** Step 2 input. */
    record PublicUrlRequest(String url) {}

    /** Step 2 output: the URL and what follows from it. */
    record PublicUrlResponse(String url, String redirectUriTemplate, String relyingPartyId) {

        static PublicUrlResponse of(PublicUrl url) {
            return new PublicUrlResponse(
                    url.value(), url.redirectUriTemplate(), url.relyingPartyId());
        }
    }

    /** Step 3 input: {@code kind} sqlite (nothing else) or postgresql (url, username, password). */
    record DatabaseRequest(String kind, String url, String username, String password) {}

    /** Step 3 test result. */
    record ProbeResponse(boolean ok, String product, String version, String problem) {

        static ProbeResponse of(DatabaseProbe probe) {
            return new ProbeResponse(
                    probe.isOk(),
                    probe.product().orElse(null),
                    probe.version().orElse(null),
                    probe.problem().orElse(null));
        }
    }

    /** Step 4 input: {@code environment} or {@code file}. */
    record MasterKeyRequest(String source) {}

    /** Step 6 input: {@code mode} open or approval; {@code allowedDomains}, empty for any. */
    record RegistrationRequest(String mode, List<String> allowedDomains) {}

    /** Step 6 output. */
    record RegistrationResponse(
            String mode,
            List<String> allowedDomains,
            boolean modePreset,
            boolean allowedDomainsPreset) {

        static RegistrationResponse of(Registration r) {
            return new RegistrationResponse(
                    r.mode().map(RegistrationMode::id).orElse(null),
                    r.allowedDomains().domains(),
                    r.modePreset(),
                    r.domainsPreset());
        }
    }

    /**
     * Step 9 input: a local account; {@code name} is the name shown, the user name when left out;
     * {@code email} needed while mail is on (a confirmation link goes to it), refused while it is
     * off.
     */
    record FirstAccountRequest(String userName, String password, String name, String email) {

        @Override
        public String toString() {
            return "FirstAccountRequest{userName=" + userName + ", password=(hidden)}";
        }
    }

    /**
     * Step 10 state.
     *
     * @param state {@code todo} or {@code done}
     * @param requires what the cluster must hold for the first user's certificate
     */
    record FirstClusterResponse(String state, String requires) {}

    /** Step 7 input. */
    record RecoveryRequest(Boolean clearAdminsByDefault) {}

    /** Step 7 output. */
    record RecoveryResponse(Boolean clearAdminsByDefault, boolean preset) {}
}
