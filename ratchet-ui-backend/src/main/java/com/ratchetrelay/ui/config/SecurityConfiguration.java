package com.ratchetrelay.ui.config;

import static com.ratchetrelay.ui.security.Authorities.ADMIN;
import static com.ratchetrelay.ui.security.Authorities.CLUSTER_STEP;
import static com.ratchetrelay.ui.security.Authorities.EMAIL_CONFIRM;
import static com.ratchetrelay.ui.security.Authorities.RECOVERY;
import static com.ratchetrelay.ui.security.Authorities.SETUP;
import static com.ratchetrelay.ui.security.Authorities.USER;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import com.ratchetrelay.ui.exception.Problems;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.security.GitHubUserLoader;
import com.ratchetrelay.ui.security.LoginMethodRegistrations;
import com.ratchetrelay.ui.security.OAuth2SignInResult;
import com.ratchetrelay.ui.security.OidcDiscovery;
import com.ratchetrelay.ui.security.OidcUserLoader;
import com.ratchetrelay.ui.security.ProviderHttp;
import com.ratchetrelay.ui.security.RecoveryModeFilter;
import com.ratchetrelay.ui.security.SecureCookies;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.security.SessionUserFilter;
import com.ratchetrelay.ui.security.SetupModeFilter;
import com.ratchetrelay.ui.security.SignInGate;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.RecoveryService;
import com.ratchetrelay.ui.service.SetupService;
import com.ratchetrelay.ui.service.SignInService;
import com.ratchetrelay.ui.service.UiAdminService;
import com.ratchetrelay.ui.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * Who may call what. The setup API needs a setup session; {@code /api/auth/*} is open (sign-in);
 * {@code /api/session} needs a session ({@code /api/session/audit} an active user); {@code
 * /api/admin} a UI admin (the routes that fix sign-in also take a recovery session); {@code
 * /api/recovery/**} a recovery session (or the recovery account's), but for its status and the
 * token; dismissing a recovery banner a UI admin; adding a cluster a UI admin, or the first account
 * while the cluster step waits; every other {@code /api} path an active user (and, before setup is
 * finished or while recovery runs, answers 503 outside what {@link
 * com.ratchetrelay.ui.security.SetupModeFilter} or {@link
 * com.ratchetrelay.ui.security.RecoveryModeFilter} lets through). A user whose password an admin
 * set holds neither until it sets a new one. OIDC and GitHub sign in through Spring Security's
 * OAuth2 login, over client registrations made from the login methods. CSRF: Spring Security's
 * single-page-app pattern (the token in the {@code XSRF-TOKEN} cookie, echoed in the {@code
 * X-XSRF-TOKEN} header). Headers: Spring Security's defaults ({@code nosniff}, {@code
 * X-Frame-Options: DENY}, HSTS over https, no caching), plus {@link #CONTENT_SECURITY_POLICY} and
 * {@code Referrer-Policy: no-referrer}.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

  /** The open sign-in routes: signing in, registering, and the links sent by mail. */
  private static final String[] OPEN_AUTH_POSTS = {
    "/api/auth/login",
    "/api/auth/register",
    "/api/auth/email/confirm",
    "/api/auth/password-reset",
    "/api/auth/password-reset/confirm",
    "/api/auth/passkey",
    "/api/auth/passkey/options"
  };

  /** The session's unlock methods, and locking and unlocking it: an active user only. */
  private static final String[] UNLOCK_PATHS = {
    "/api/session/passkeys",
    "/api/session/passkeys/**",
    "/api/session/passphrase",
    "/api/session/unlock",
    "/api/session/unlock/**",
    "/api/session/lock"
  };

  /**
   * The content security policy of every answer: the app's own scripts, styles, fonts and API only;
   * images also as {@code data:} URLs; no plugins, no {@code <base>}, forms posting only here, and
   * never inside a frame. No inline script or {@code <style>} (Vite's build emits none).
   */
  static final String CONTENT_SECURITY_POLICY =
      """
      default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; \
      font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self'; \
      form-action 'self'; frame-ancestors 'none'\
      """;

  /**
   * The admin routes a recovery session may use to fix sign-in ({@link RecoveryModeFilter} lets
   * them through only while recovery runs).
   */
  private static final String[] RECOVERY_ADMIN_PATHS = {
    "/api/admin/providers",
    "/api/admin/providers/**",
    "/api/admin/domains",
    "/api/admin/settings",
    "/api/admin/registrations",
    "/api/admin/registrations/*/approve",
    "/api/admin/registrations/*/refuse",
    "/api/admin/users/*/enable",
    "/api/admin/users/*/disable"
  };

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
      UiAdminService admins,
      RecoveryService recovery)
      throws Exception {
    LoginMethodRegistrations registrations =
        new LoginMethodRegistrations(methods, discovery, setup, github);
    OAuth2SignInResult result = new OAuth2SignInResult(contexts, audit);
    OidcUserLoader oidcUsers = new OidcUserLoader(methods, signIns, gate);
    GitHubUserLoader gitHubUsers = new GitHubUserLoader(github, signIns, gate);
    CookieCsrfTokenRepository csrfTokens = CookieCsrfTokenRepository.withHttpOnlyFalse();
    csrfTokens.setCookieCustomizer(secureCookies::customize);

    http.authorizeHttpRequests(SecurityConfiguration::accessRules);
    http.csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokens));
    http.securityContext(context -> context.securityContextRepository(contexts));
    http.requestCache(cache -> cache.disable());
    http.headers(headers -> {
      headers.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY));
      headers.referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER));
    });
    http.oauth2Login(login -> {
      login.clientRegistrationRepository(registrations);
      login.authorizedClientRepository(new NoAuthorizedClients());
      login.loginPage("/");
      login.tokenEndpoint(token -> token.accessTokenResponseClient(ProviderHttp.tokenClient()));
      login.userInfoEndpoint(info -> info.oidcUserService(oidcUsers).userService(gitHubUsers));
      login.successHandler(result);
      login.failureHandler(result);
      login.withObjectPostProcessor(new RedirectFailures(result));
    });
    http.logout(logout -> {
      logout.logoutUrl("/api/session/logout");
      logout.addLogoutHandler((request, response, who) -> signedOut(audit, who));
      logout.logoutSuccessHandler(SecurityConfiguration::signedOutAnswer);
    });
    http.exceptionHandling(errors -> {
      errors.authenticationEntryPoint(SecurityConfiguration::noSession);
      errors.accessDeniedHandler(SecurityConfiguration::notAllowed);
    });
    http.addFilterBefore(
        new SessionUserFilter(users, admins, contexts, setup, recovery), AuthorizationFilter.class);
    http.addFilterBefore(new RecoveryModeFilter(recovery), AuthorizationFilter.class);
    http.addFilterBefore(new SetupModeFilter(setup, recovery), AuthorizationFilter.class);
    return http.build();
  }

  /** Sign-out answers 204 and no body. */
  private static void signedOutAnswer(
      HttpServletRequest request, HttpServletResponse response, Authentication who) {
    response.setStatus(HttpStatus.NO_CONTENT.value());
  }

  /** A request that needs a session came without one. */
  private static void noSession(
      HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
      throws IOException {
    Problems.write(
        response,
        HttpStatus.UNAUTHORIZED,
        "a session is needed",
        Problems.reason(RefusedException.Reason.NOT_SIGNED_IN));
  }

  /** The request lacks its CSRF token or carries a wrong one, or the session may not do this. */
  private static void notAllowed(
      HttpServletRequest request, HttpServletResponse response, AccessDeniedException e)
      throws IOException {
    if (e instanceof CsrfException) {
      Problems.write(
          response,
          HttpStatus.FORBIDDEN,
          "the CSRF token is missing or does not match the session",
          Problems.reason(RefusedException.Reason.CSRF_TOKEN));
      return;
    }

    Problems.write(
        response,
        HttpStatus.FORBIDDEN,
        "this session may not do this",
        Problems.reason(RefusedException.Reason.NOT_ALLOWED));
  }

  private static void signedOut(AuditService audit, Authentication authentication) {
    Optional<SessionUser> user = SessionUser.of(authentication);

    if (user.isPresent()) {
      audit.record(
          AuditEvent.builder("auth.sign-out", AuditOutcome.OK).userId(user.get().id()).build());
    }
  }

  /**
   * Sends a failure while redirecting to a provider (an unknown or disabled method) to the same
   * handler as a failed sign-in, so the browser gets the same answer.
   */
  private static final class RedirectFailures
      implements ObjectPostProcessor<OAuth2AuthorizationRequestRedirectFilter> {

    private final OAuth2SignInResult result;

    RedirectFailures(OAuth2SignInResult result) {
      this.result = result;
    }

    @Override
    public <FilterT extends OAuth2AuthorizationRequestRedirectFilter> FilterT postProcess(
        FilterT filter) {
      filter.setAuthenticationFailureHandler(result);
      return filter;
    }
  }

  /**
   * Keeps no authorized clients: the UI uses a provider's tokens only to learn who signed in, then
   * drops them (Spring's default would keep every access token in memory).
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

  /** Who may call what, path by path: the first rule that matches decides. */
  private static void accessRules(
      AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry
          rules) {
    rules.requestMatchers(GET, "/api/setup").permitAll();
    rules.requestMatchers(POST, "/api/setup/session").permitAll();
    rules.requestMatchers("/api/setup/**").hasAuthority(SETUP);
    rules.requestMatchers(GET, "/api/auth/methods").permitAll();
    rules.requestMatchers(POST, OPEN_AUTH_POSTS).permitAll();
    rules.requestMatchers(GET, "/api/session/audit").hasAuthority(USER);
    rules.requestMatchers(PUT, "/api/session/email").hasAnyAuthority(USER, EMAIL_CONFIRM);
    rules.requestMatchers(POST, "/api/session/email/resend").hasAnyAuthority(USER, EMAIL_CONFIRM);
    rules.requestMatchers(UNLOCK_PATHS).hasAuthority(USER);
    rules.requestMatchers("/api/session", "/api/session/**").authenticated();
    rules.requestMatchers(GET, "/api/recovery").permitAll();
    rules.requestMatchers(POST, "/api/recovery/session").permitAll();
    rules.requestMatchers("/api/recovery/**").hasAuthority(RECOVERY);
    rules.requestMatchers(RECOVERY_ADMIN_PATHS).hasAnyAuthority(ADMIN, RECOVERY);
    rules.requestMatchers("/api/admin", "/api/admin/**").hasAuthority(ADMIN);
    rules.requestMatchers(POST, "/api/banners/recovery/*/dismiss").hasAuthority(ADMIN);
    rules.requestMatchers(POST, "/api/clusters").hasAnyAuthority(ADMIN, CLUSTER_STEP);
    rules
        .requestMatchers(GET, "/api/clusters/issuer-key-stores")
        .hasAnyAuthority(ADMIN, CLUSTER_STEP);
    rules.requestMatchers("/api", "/api/**").hasAuthority(USER);
    rules.anyRequest().permitAll();
  }
}
