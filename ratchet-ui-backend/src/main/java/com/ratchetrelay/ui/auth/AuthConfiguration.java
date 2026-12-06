package com.ratchetrelay.ui.auth;

import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.store.Database;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** The login methods. */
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
    LoginMethods loginMethods(LoginPresets presets, Database database, Keyring keyring, OidcDiscovery discovery,
                              AuditLog audit, Clock clock) {
        return new StoredLoginMethods(presets, database, keyring, discovery, audit, clock);
    }
}
