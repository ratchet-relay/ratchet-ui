package com.ratchetrelay.ui.setup;

import com.ratchetrelay.ui.auth.Authorities;
import com.ratchetrelay.ui.store.DatabaseConfig;
import com.ratchetrelay.ui.store.DatabaseKind;
import com.ratchetrelay.ui.store.DatabaseProbe;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The wizard's REST API, steps 1 to 4 (setup mode only). */
@RestController
@RequestMapping("/api/setup")
public class SetupController {

    private final SetupService setup;
    private final SecurityContextRepository contexts;

    SetupController(SetupService setup, SecurityContextRepository contexts) {
        this.setup = setup;
        this.contexts = contexts;
    }

    /** Where setup stands; open to anyone (no values, no secrets). */
    @GetMapping
    SetupResponse status() {
        return SetupResponse.of(setup.status());
    }

    /** Step 1: the token from the log opens a setup session. */
    @PostMapping("/session")
    ResponseEntity<?> openSession(@RequestBody TokenRequest body, HttpServletRequest request,
                                  HttpServletResponse response) {
        TokenCheck check = setup.checkToken(body.token(), request.getRemoteAddr());
        switch (check) {
            case ACCEPTED -> {
                request.getSession(true);
                request.changeSessionId();
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated("setup", null,
                    List.of(new SimpleGrantedAuthority(Authorities.SETUP))));
                SecurityContextHolder.setContext(context);
                contexts.saveContext(context, request, response);
                return ResponseEntity.noContent().build();
            }
            case REFUSED -> {
                return problem(HttpStatus.UNAUTHORIZED, "the setup token is wrong; it is in the server log");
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
        return setup.publicUrl().map(PublicUrlResponse::of).orElse(new PublicUrlResponse(null, null, null));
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
            throw new SetupException(SetupException.Reason.INVALID, "source is needed: environment or file");
        }
        setup.setMasterKey(MasterKeyChoice.fromId(body.source()));
        return SetupResponse.of(setup.status());
    }

    private DatabaseConfig config(DatabaseRequest body) {
        if (body.kind() == null) {
            throw new SetupException(SetupException.Reason.INVALID, "kind is needed: sqlite or postgresql");
        }
        try {
            DatabaseKind kind = DatabaseKind.fromId(body.kind());
            return kind == DatabaseKind.SQLITE ? setup.sqliteInDataDirectory()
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
                steps.add(new StepView(e.getKey().number(), e.getKey().name(),
                    e.getValue().name().toLowerCase(Locale.ROOT)));
            }
            return new SetupResponse(status.isDone() ? "done" : "setup", steps,
                status.next().map(Enum::name).orElse(null));
        }
    }

    /** One step. */
    record StepView(int number, String step, String state) {
    }

    /** Step 1 input. */
    record TokenRequest(String token) {
    }

    /** Step 2 input. */
    record PublicUrlRequest(String url) {
    }

    /** Step 2 output: the URL and what follows from it. */
    record PublicUrlResponse(String url, String redirectUriTemplate, String relyingPartyId) {

        static PublicUrlResponse of(PublicUrl url) {
            return new PublicUrlResponse(url.value(), url.redirectUriTemplate(), url.relyingPartyId());
        }
    }

    /** Step 3 input: {@code kind} sqlite (nothing else) or postgresql (url, username, password). */
    record DatabaseRequest(String kind, String url, String username, String password) {
    }

    /** Step 3 test result. */
    record ProbeResponse(boolean ok, String product, String version, String problem) {

        static ProbeResponse of(DatabaseProbe probe) {
            return new ProbeResponse(probe.isOk(), probe.product().orElse(null), probe.version().orElse(null),
                probe.problem().orElse(null));
        }
    }

    /** Step 4 input: {@code environment} or {@code file}. */
    record MasterKeyRequest(String source) {
    }
}
