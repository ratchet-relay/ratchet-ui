package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.api.Problems;
import com.ratchetrelay.ui.setup.SetupModeFilter;
import com.ratchetrelay.ui.setup.SetupService;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

/**
 * Who may call what. U1: the setup API with a setup session; every other {@code /api} path is closed
 * until sign-in exists (U2). CSRF: Spring Security's single-page-app pattern (the token in the
 * {@code XSRF-TOKEN} cookie, echoed in the {@code X-XSRF-TOKEN} header).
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
    SecurityFilterChain appChain(HttpSecurity http, SetupService setup, SecurityContextRepository contexts)
        throws Exception {
        http.authorizeHttpRequests(a -> a
                .requestMatchers(HttpMethod.GET, "/api/setup").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/setup/session").permitAll()
                .requestMatchers("/api/setup/**").hasAuthority(Authorities.SETUP)
                .requestMatchers("/api", "/api/**").denyAll()
                .anyRequest().permitAll())
            .csrf(c -> c.spa())
            .securityContext(s -> s.securityContextRepository(contexts))
            .requestCache(r -> r.disable())
            .exceptionHandling(e -> e
                .authenticationEntryPoint((request, response, ex) ->
                    Problems.write(response, HttpStatus.UNAUTHORIZED, "a session is needed"))
                .accessDeniedHandler((request, response, ex) ->
                    Problems.write(response, HttpStatus.FORBIDDEN, "not allowed, or the CSRF token is missing")))
            .addFilterBefore(new SetupModeFilter(setup), AuthorizationFilter.class);
        return http.build();
    }
}
