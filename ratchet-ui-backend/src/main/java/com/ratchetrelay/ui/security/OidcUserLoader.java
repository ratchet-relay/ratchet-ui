package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.model.auth.ExternalIdentity;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.SignInService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/**
 * An OIDC sign-in, after Spring checked the ID token (and read the user info endpoint): the
 * identity is the issuer and {@code sub}; the e-mail counts as verified with {@code email_verified}
 * true, or with no such claim when the method's "verifies e-mail" switch is on. Then {@link
 * SignInService#external} decides.
 */
public final class OidcUserLoader implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private final OidcUserService delegate = new OidcUserService();
    private final LoginMethodService methods;
    private final SignInService signIns;
    private final SignInGate gate;

    public OidcUserLoader(LoginMethodService methods, SignInService signIns, SignInGate gate) {
        DefaultOAuth2UserService userInfo = new DefaultOAuth2UserService();
        userInfo.setRestOperations(ProviderHttp.userInfo());
        delegate.setOauth2UserService(userInfo);
        this.methods = methods;
        this.signIns = signIns;
        this.gate = gate;
    }

    @Override
    public OidcUser loadUser(OidcUserRequest request) {
        String slug = request.getClientRegistration().getRegistrationId();
        Authentication before = SecurityContextHolder.getContext().getAuthentication();

        try {
            SignInMode mode = gate.mode(before, slug);
            OidcUser oidc = delegate.loadUser(request);
            boolean switchOn = methods.find(slug).map(LoginMethod::verifiesEmail).orElse(false);
            ExternalIdentity identity =
                    ExternalIdentity.builder(
                                    slug,
                                    request.getClientRegistration()
                                            .getProviderDetails()
                                            .getIssuerUri(),
                                    oidc.getSubject())
                            .email(
                                    oidc.getEmail(),
                                    emailVerified(
                                            oidc.getEmail(), oidc.getEmailVerified(), switchOn))
                            .displayName(
                                    oidc.getFullName() != null
                                            ? oidc.getFullName()
                                            : oidc.getPreferredUsername())
                            .build();
            AppUser user = signIns.external(identity, mode);
            return new SignedInOidcUser(
                    oidc, Sessions.authentication(user, Sessions.hasSetup(before)));
        } catch (SignInRefusedException e) {
            throw refused(e);
        }
    }

    /**
     * Whether an OIDC e-mail counts as verified.
     *
     * @param email the {@code email} claim, or null
     * @param claim the {@code email_verified} claim, or null when absent
     * @param switchOn the method's "verifies e-mail" switch
     * @return true when the claim says so, or the claim is absent and the switch is on
     */
    static boolean emailVerified(String email, Boolean claim, boolean switchOn) {
        if (email == null || email.isBlank()) {
            return false;
        }

        return claim != null ? claim : switchOn;
    }

    static OAuth2AuthenticationException refused(SignInRefusedException e) {
        return new OAuth2AuthenticationException(
                new OAuth2Error(e.reason().id(), e.getMessage(), null), e.getMessage(), e);
    }
}
