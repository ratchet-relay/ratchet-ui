package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.setup.SetupService;
import com.ratchetrelay.ui.store.Database;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;

/** The login methods and the pieces of sign-in. */
@Configuration(proxyBeanMethods = false)
public class AuthConfiguration {

    @Bean
    LoginPresets loginPresets(Environment environment) {
        return LoginPresets.read(environment);
    }

    @Bean
    OidcDiscovery oidcDiscovery() {
        return new HttpOidcDiscovery();
    }

    @Bean
    LoginMethods loginMethods(
            LoginPresets presets,
            Database database,
            Keyring keyring,
            OidcDiscovery discovery,
            AuditLog audit,
            Clock clock) {
        return new StoredLoginMethods(presets, database, keyring, discovery, audit, clock);
    }

    @Bean
    GitHubEndpoints gitHubEndpoints(Environment environment) {
        return GitHubEndpoints.read(environment);
    }

    @Bean
    SignInGate signInGate(SetupService setup, AuditLog audit) {
        return new SignInGate(setup, audit);
    }

    @Bean
    SecureCookies secureCookies(ObjectProvider<SetupService> setup) {
        return new SecureCookies(setup);
    }

    /**
     * The session cookie gets {@code Secure} whenever the public URL is https (see {@link
     * SecureCookies}).
     */
    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> secureSessionCookie(
            SecureCookies secure) {
        return factory ->
                factory.addContextCustomizers(context ->
                        context.setCookieProcessor(secure.wrap(context.getCookieProcessor())));
    }

    /** Picked up by Spring Security's OAuth2 login for ID tokens. */
    @Bean
    JwtDecoderFactory<ClientRegistration> idTokenDecoders() {
        return new IdTokenDecoders();
    }

    /** Nobody until certificates exist (U3). */
    @Bean
    UiAdmins uiAdmins() {
        return new NoUiAdmins();
    }
}
