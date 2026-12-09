package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.model.auth.ExternalIdentity;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.service.LoginMethodService;
import com.ratchetrelay.ui.service.SignInService;
import java.util.Locale;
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
 * identity is the issuer and {@code sub}. The provider vouches for the e-mail with {@code
 * email_verified} true or, without that claim, Entra's optional claim {@code xms_edov} true (the
 * address's domain is one the user's tenant verified). With neither claim, the method's "verifies
 * e-mail" switch counts it verified for the allowed domains only. Then {@link
 * SignInService#external} decides.
 */
public final class OidcUserLoader implements OAuth2UserService<OidcUserRequest, OidcUser> {

  /** Entra's optional claim: the e-mail's domain is one the user's tenant verified. */
  static final String DOMAIN_OWNER_VERIFIED = "xms_edov";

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
      ExternalIdentity.Builder builder =
          ExternalIdentity.builder(
                  slug,
                  request.getClientRegistration().getProviderDetails().getIssuerUri(),
                  oidc.getSubject())
              .displayName(
                  oidc.getFullName() != null ? oidc.getFullName() : oidc.getPreferredUsername());
      EmailCheck check =
          emailCheck(
              oidc.getEmail(),
              oidc.getEmailVerified(),
              flag(oidc.getClaims().get(DOMAIN_OWNER_VERIFIED)),
              switchOn);

      if (check == EmailCheck.SWITCH) {
        builder.emailVerifiedBySwitch(oidc.getEmail());
      } else {
        builder.email(oidc.getEmail(), check == EmailCheck.PROVIDER);
      }

      ExternalIdentity identity = builder.build();
      AppUser user = signIns.external(identity, mode);
      return new SignedInOidcUser(oidc, Sessions.authentication(user, before, mode));
    } catch (SignInRefusedException e) {
      throw refused(e);
    } catch (RefusedException e) {
      throw refused(e);
    }
  }

  /**
   * How an OIDC e-mail counts: {@code email_verified} when present, else Entra's {@code xms_edov}
   * when present, else the method's switch.
   *
   * @param email the {@code email} claim, or null
   * @param emailVerified the {@code email_verified} claim, or null when absent
   * @param domainOwnerVerified the {@code xms_edov} claim, or null when absent
   * @param switchOn the method's "verifies e-mail" switch
   * @return how it counts
   */
  static EmailCheck emailCheck(
      String email, Boolean emailVerified, Boolean domainOwnerVerified, boolean switchOn) {
    if (email == null || email.isBlank()) {
      return EmailCheck.NONE;
    }

    Boolean claim = emailVerified != null ? emailVerified : domainOwnerVerified;

    if (claim != null) {
      return claim ? EmailCheck.PROVIDER : EmailCheck.NONE;
    }

    return switchOn ? EmailCheck.SWITCH : EmailCheck.NONE;
  }

  /**
   * A boolean claim as sent: a JSON boolean, or the text {@code true}, {@code false}, {@code 1} or
   * {@code 0}; null when absent or anything else.
   */
  static Boolean flag(Object claim) {
    if (claim instanceof Boolean b) {
      return b;
    }

    if (claim instanceof String text) {
      return switch (text.strip().toLowerCase(Locale.ROOT)) {
        case "true", "1" -> Boolean.TRUE;
        case "false", "0" -> Boolean.FALSE;
        default -> null;
      };
    }

    return null;
  }

  /** How an OIDC e-mail counts. */
  enum EmailCheck {
    /** Not verified (or no e-mail). */
    NONE,
    /** Verified by the method's switch alone: for the allowed domains only. */
    SWITCH,
    /** Vouched for by the provider's claim. */
    PROVIDER
  }

  static OAuth2AuthenticationException refused(SignInRefusedException e) {
    return new OAuth2AuthenticationException(
        new OAuth2Error(e.reason().id(), e.getMessage(), null), e.getMessage(), e);
  }

  /** A refusal of the sign-in's service (a recovery run's second account), already audited. */
  static OAuth2AuthenticationException refused(RefusedException e) {
    return new OAuth2AuthenticationException(
        new OAuth2Error(e.reason().id(), e.getMessage(), null), e.getMessage(), e);
  }
}
