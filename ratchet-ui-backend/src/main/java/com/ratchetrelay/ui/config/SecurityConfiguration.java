package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.exception.Problems;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.security.Authorities;
import com.ratchetrelay.ui.security.GitHubUserLoader;
import com.ratchetrelay.ui.security.LoginMethodRegistrations;
import com.ratchetrelay.ui.security.OAuth2SignInResult;
import com.ratchetrelay.ui.security.OidcDiscovery;
import com.ratchetrelay.ui.security.OidcUserLoader;
import com.ratchetrelay.ui.security.ProviderHttp;
import com.ratchetrelay.ui.security.SecureCookies;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.security.SessionUserFilter;
import com.ratchetrelay.ui.security.SetupModeFilter;
import com.ratchetrelay.ui.security.SignInGate;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.SignInService;
import com.ratchetrelay.ui.service.UiAdminService;
import com.ratchetrelay.ui.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

/**
 * Who may call what. The setup API needs a setup session; {@code /api/auth/*} is open (sign-in);
 * {@code /api/session} needs a session ({@code /api/session/audit} an active user); {@code
 * /api/admin} a UI admin; every other {@code /api} path an active user (and, before setup is
 * finished, answers 503). A user whose password an admin set holds neither until it sets a new one.
 * OIDC and GitHub sign in through Spring Security's OAuth2 login, over client registrations made
 * from the login methods. CSRF: Spring Security's single-page-app pattern (the token in the {@code
 * XSRF-TOKEN} cookie, echoed in the {@code X-XSRF-TOKEN} header).
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /** The actuator, on its own management port: open there; operators keep that port private. */
    @Bean
    @Order(1)
    SecurityFilterChain managementChain(HttpSecurity http) throws Exception {
        http.securityMatcher(EndpointRequest.toAnyEndpoint())
                .authorizeHttpRequests(a -> a.anyRequest().permitAll())
                .csrf(c -> c.disable())
                .requestCache(r -> r.disable())
                .sessionManagement(s -> s.disable());
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain appChain(
            HttpSecurity http,
            SetupService setup,
            SecurityContextRepository contexts,
            LoginMethodService methods,
            OidcDiscovery discovery,
            GitHubEndpoints github,
            SignInService signIns,
            SignInGate gate,
            UserService users,
            AuditService audit,
            SecureCookies secureCookies,
            UiAdminService admins)
            throws Exception {
        LoginMethodRegistrations registrations =
                new LoginMethodRegistrations(methods, discovery, setup, github);
        OAuth2SignInResult result = new OAuth2SignInResult(contexts, audit);
        CookieCsrfTokenRepository csrfTokens = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokens.setCookieCustomizer(secureCookies::customize);
        http.authorizeHttpRequests(a ->
                        a.requestMatchers(HttpMethod.GET, "/api/setup")
                                .permitAll()
                                .requestMatchers(HttpMethod.POST, "/api/setup/session")
                                .permitAll()
                                .requestMatchers("/api/setup/**")
                                .hasAuthority(Authorities.SETUP)
                                .requestMatchers(HttpMethod.GET, "/api/auth/methods")
                                .permitAll()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/auth/login",
                                        "/api/auth/register",
                                        "/api/auth/email/confirm",
                                        "/api/auth/password-reset",
                                        "/api/auth/password-reset/confirm",
                                        "/api/auth/passkey",
                                        "/api/auth/passkey/options")
                                .permitAll()
                                .requestMatchers(HttpMethod.GET, "/api/session/audit")
                                .hasAuthority(Authorities.USER)
                                .requestMatchers(HttpMethod.PUT, "/api/session/email")
                                .hasAnyAuthority(Authorities.USER, Authorities.EMAIL_CONFIRM)
                                .requestMatchers(
                                        "/api/session/passkeys",
                                        "/api/session/passkeys/**",
                                        "/api/session/passphrase",
                                        "/api/session/unlock",
                                        "/api/session/unlock/**",
                                        "/api/session/lock")
                                .hasAuthority(Authorities.USER)
                                .requestMatchers("/api/session", "/api/session/**")
                                .authenticated()
                                .requestMatchers("/api/admin", "/api/admin/**")
                                .hasAuthority(Authorities.ADMIN)
                                .requestMatchers(HttpMethod.POST, "/api/clusters")
                                .hasAuthority(Authorities.ADMIN)
                                .requestMatchers("/api", "/api/**")
                                .hasAuthority(Authorities.USER)
                                .anyRequest()
                                .permitAll())
                .csrf(c -> c.spa().csrfTokenRepository(csrfTokens))
                .securityContext(s -> s.securityContextRepository(contexts))
                .requestCache(r -> r.disable())
                .oauth2Login(o ->
                        o.clientRegistrationRepository(registrations)
                                .authorizedClientRepository(new NoAuthorizedClients())
                                .loginPage("/")
                                .tokenEndpoint(t ->
                                        t.accessTokenResponseClient(ProviderHttp.tokenClient()))
                                .userInfoEndpoint(u ->
                                        u.oidcUserService(
                                                        new OidcUserLoader(methods, signIns, gate))
                                                .userService(
                                                        new GitHubUserLoader(
                                                                github, signIns, gate)))
                                .successHandler(result)
                                .failureHandler(result)
                                .withObjectPostProcessor(
                                        new ObjectPostProcessor<
                                                OAuth2AuthorizationRequestRedirectFilter>() {
                                            @Override
                                            public <
                                                            O extends
                                                                    OAuth2AuthorizationRequestRedirectFilter>
                                                    O postProcess(O filter) {
                                                filter.setAuthenticationFailureHandler(result);
                                                return filter;
                                            }
                                        }))
                .logout(l ->
                        l.logoutUrl("/api/session/logout")
                                .addLogoutHandler((request, response, authentication) ->
                                        signedOut(audit, authentication))
                                .logoutSuccessHandler((request, response, authentication) ->
                                        response.setStatus(HttpStatus.NO_CONTENT.value())))
                .exceptionHandling(e ->
                        e.authenticationEntryPoint((request, response, ex) ->
                                        Problems.write(
                                                response,
                                                HttpStatus.UNAUTHORIZED,
                                                "a session is needed"))
                                .accessDeniedHandler((request, response, ex) ->
                                        Problems.write(
                                                response,
                                                HttpStatus.FORBIDDEN,
                                                "not allowed, or the CSRF token is missing")))
                .addFilterBefore(
                        new SessionUserFilter(users, admins, contexts, setup),
                        AuthorizationFilter.class)
                .addFilterBefore(new SetupModeFilter(setup), AuthorizationFilter.class);
        return http.build();
    }

    private static void signedOut(AuditService audit, Authentication authentication) {
        Optional<SessionUser> user = SessionUser.of(authentication);

        if (user.isPresent()) {
            audit.record(
                    AuditEvent.builder("auth.sign-out", AuditOutcome.OK)
                            .userId(user.get().id())
                            .build());
        }
    }

    /**
     * Keeps no authorized clients: the UI uses a provider's tokens only to learn who signed in,
     * then drops them (Spring's default would keep every access token in memory).
     */
    private static final class NoAuthorizedClients implements OAuth2AuthorizedClientRepository {

        @Override
        public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(
                String clientRegistrationId, Authentication principal, HttpServletRequest request) {
            return null;
        }

        @Override
        public void saveAuthorizedClient(
                OAuth2AuthorizedClient authorizedClient,
                Authentication principal,
                HttpServletRequest request,
                HttpServletResponse response) {}

        @Override
        public void removeAuthorizedClient(
                String clientRegistrationId,
                Authentication principal,
                HttpServletRequest request,
                HttpServletResponse response) {}
    }
}
