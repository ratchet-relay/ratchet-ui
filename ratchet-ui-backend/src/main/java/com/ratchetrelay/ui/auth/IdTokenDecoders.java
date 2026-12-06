package com.ratchetrelay.ui.auth;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenDecoderFactory;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;

/**
 * ID token decoders, one per method as it stands. Spring's factory keeps a decoder per registration id
 * forever; a method whose issuer, keys or client id changed under the same slug would keep checking
 * against the old ones. Here the key holds all three.
 */
final class IdTokenDecoders implements JwtDecoderFactory<ClientRegistration> {

    private final Map<String, JwtDecoder> decoders = new ConcurrentHashMap<>();

    @Override
    public JwtDecoder createDecoder(ClientRegistration registration) {
        String key = registration.getRegistrationId() + "\n" + registration.getProviderDetails().getIssuerUri() + "\n"
            + registration.getProviderDetails().getJwkSetUri() + "\n" + registration.getClientId();
        return decoders.computeIfAbsent(key, k -> new OidcIdTokenDecoderFactory().createDecoder(registration));
    }
}
