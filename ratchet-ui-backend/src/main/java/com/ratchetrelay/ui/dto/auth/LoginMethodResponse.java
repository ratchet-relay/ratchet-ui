package com.ratchetrelay.ui.dto.auth;

import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.model.auth.ProviderLogo;
import com.ratchetrelay.ui.support.ApiNames;
import org.jspecify.annotations.Nullable;

/**
 * A login method as the wizard and admins see it, with the redirect URI to register at the provider
 * (null for local accounts, or before the public URL is set); never the client secret. {@code
 * logo}: the logo a provider's button shows ({@code github}, {@code google}, {@code oidc}), null
 * for local accounts and passkeys.
 */
public record LoginMethodResponse(
    String slug,
    String kind,
    @Nullable String logo,
    String name,
    @Nullable String clientId,
    @Nullable String issuer,
    boolean verifiesEmail,
    boolean enabled,
    boolean preset,
    boolean hasClientSecret,
    @Nullable String redirectUri) {

  /**
   * @param m the method
   * @param publicUrl the public URL, or null
   * @return the view
   */
  public static LoginMethodResponse of(LoginMethod m, String publicUrl) {
    String redirect =
        m.kind() == LoginMethodKind.LOCAL
                || m.kind() == LoginMethodKind.PASSKEY
                || publicUrl == null
            ? null
            : publicUrl + "/login/oauth2/code/" + m.slug();
    return new LoginMethodResponse(
        m.slug(),
        m.kind().id(),
        ProviderLogo.of(m).map(ApiNames::of).orElse(null),
        m.displayName(),
        m.clientId().orElse(null),
        m.issuer().orElse(null),
        m.verifiesEmail(),
        m.enabled(),
        m.preset(),
        m.hasClientSecret(),
        redirect);
  }
}
