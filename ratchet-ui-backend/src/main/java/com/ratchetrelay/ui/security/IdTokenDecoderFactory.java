package com.ratchetrelay.ui.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import java.net.MalformedURLException;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenDecoderFactory;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.converter.ClaimTypeConverter;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * ID token decoders, one per method as it stands. Spring's factory keeps a decoder per registration
 * id forever; a method whose issuer, keys or client id changed under the same slug would keep
 * checking against the old ones. Here the key holds all four. Each decoder is what Spring's factory
 * makes (RS256, the OIDC ID token checks, the standard claim types), but reads the JWKS through
 * {@link ProviderHttp} (timeouts and a size limit; Spring's factory offers no way to set them).
 */
public final class IdTokenDecoderFactory implements JwtDecoderFactory<ClientRegistration> {

    private final Map<String, JwtDecoder> decoders = new ConcurrentHashMap<>();

    @Override
    public JwtDecoder createDecoder(ClientRegistration registration) {
        String key =
                registration.getRegistrationId()
                        + "\n"
                        + registration.getProviderDetails().getIssuerUri()
                        + "\n"
                        + registration.getProviderDetails().getJwkSetUri()
                        + "\n"
                        + registration.getClientId();
        return decoders.computeIfAbsent(key, k -> decoder(registration));
    }

    private static JwtDecoder decoder(ClientRegistration registration) {
        String jwkSetUri = registration.getProviderDetails().getJwkSetUri();

        if (jwkSetUri == null || jwkSetUri.isBlank()) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error(
                            "missing_signature_verifier",
                            "no JWK set URI for the login method \""
                                    + registration.getRegistrationId()
                                    + "\"",
                            null));
        }

        JWKSource<SecurityContext> keys;

        try {
            keys =
                    JWKSourceBuilder.create(URI.create(jwkSetUri).toURL(), ProviderHttp.jwks())
                            .build();
        } catch (MalformedURLException | IllegalArgumentException e) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error(
                            "missing_signature_verifier",
                            "the JWK set URI of the login method \""
                                    + registration.getRegistrationId()
                                    + "\" is not a URL",
                            null));
        }

        DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
        processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, keys));
        // The claims are checked by Spring's validators below, as Spring's own builder does.
        processor.setJWTClaimsSetVerifier((claims, context) -> {});
        NimbusJwtDecoder decoder = new NimbusJwtDecoder(processor);
        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        new JwtTimestampValidator(), new OidcIdTokenValidator(registration)));
        decoder.setClaimSetConverter(
                new ClaimTypeConverter(
                        OidcIdTokenDecoderFactory.createDefaultClaimTypeConverters()));
        return decoder;
    }
}
