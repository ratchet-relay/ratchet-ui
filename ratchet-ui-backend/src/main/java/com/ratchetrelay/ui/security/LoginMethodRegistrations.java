package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.config.GitHubEndpoints;
import com.ratchetrelay.ui.exception.OidcDiscoveryException;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.model.auth.OidcProvider;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.SetupService;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;

/**
 * The OAuth2 client registrations, made on each use from the enabled {@link LoginMethodService} (a
 * change to a method counts at once): the client secret from {@link
 * LoginMethodService#clientSecret}, OIDC endpoints from the issuer's discovery document ({@link
 * OidcDiscovery#cached}), GitHub's from {@link GitHubEndpoints}. The redirect URI is {@code <public
 * URL>/login/oauth2/code/<slug>}. PKCE is on for every method.
 */
public final class LoginMethodRegistrations implements ClientRegistrationRepository {

    /** The scopes asked of OIDC providers. */
    static final String[] OIDC_SCOPES = {"openid", "email", "profile"};

    /**
     * The scopes asked of GitHub: the profile, and the e-mail addresses with their verified flag.
     */
    static final String[] GITHUB_SCOPES = {"read:user", "user:email"};

    private static final Logger LOG = LoggerFactory.getLogger(LoginMethodRegistrations.class);

    private final LoginMethodService methods;
    private final OidcDiscovery discovery;
    private final SetupService setup;
    private final GitHubEndpoints github;

    /**
     * @param methods the login methods
     * @param discovery reads OIDC discovery documents
     * @param setup the public URL
     * @param github where GitHub is
     */
    public LoginMethodRegistrations(
            LoginMethodService methods,
            OidcDiscovery discovery,
            SetupService setup,
            GitHubEndpoints github) {
        this.methods = methods;
        this.discovery = discovery;
        this.setup = setup;
        this.github = github;
    }

    /**
     * The registration of an enabled OIDC or GitHub method.
     *
     * @param registrationId the method's slug
     * @return the registration, or null for an unknown, disabled or local method, or one that
     *     cannot be used now (no public URL, the discovery document unreadable)
     */
    @Override
    public ClientRegistration findByRegistrationId(String registrationId) {
        Optional<LoginMethod> found =
                methods.find(registrationId)
                        .filter(m -> m.enabled() && m.kind() != LoginMethodKind.LOCAL);
        Optional<PublicUrl> url = setup.publicUrl();

        if (found.isEmpty() || url.isEmpty()) {
            return null;
        }

        LoginMethod method = found.get();
        Optional<String> secret = methods.clientSecret(method.slug());

        if (method.clientId().isEmpty() || secret.isEmpty()) {
            return null;
        }

        ClientRegistration.Builder b =
                ClientRegistration.withRegistrationId(method.slug())
                        .clientId(method.clientId().get())
                        .clientSecret(secret.get())
                        .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                        .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                        .redirectUri(url.get().value() + "/login/oauth2/code/" + method.slug())
                        .clientName(method.displayName())
                        .clientSettings(
                                ClientRegistration.ClientSettings.builder()
                                        .requireProofKey(true)
                                        .build());

        if (method.kind() == LoginMethodKind.GITHUB) {
            return b.scope(GITHUB_SCOPES)
                    .authorizationUri(github.authorizationUri().toString())
                    .tokenUri(github.tokenUri().toString())
                    .userInfoUri(github.apiUri() + "/user")
                    .userNameAttributeName("id")
                    .build();
        }

        OidcProvider provider;

        try {
            provider = discovery.cached(method.issuer().orElseThrow());
        } catch (OidcDiscoveryException e) {
            LOG.warn("Login method {} cannot be used now: {}", method.slug(), e.getMessage());
            return null;
        }

        b.scope(OIDC_SCOPES)
                .authorizationUri(provider.authorizationEndpoint().toString())
                .tokenUri(provider.tokenEndpoint().toString())
                .jwkSetUri(provider.jwksUri().toString())
                .issuerUri(provider.issuer())
                .userNameAttributeName("sub");
        provider.userInfoEndpoint().ifPresent(u -> b.userInfoUri(u.toString()));
        return b.build();
    }
}
