package com.ratchetrelay.ui.dto.auth;

import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;

/**
 * A login method as the wizard and admins see it, with the redirect URI to register at the provider
 * (null for local accounts, or before the public URL is set); never the client secret.
 */
public record LoginMethodResponse(
        String slug,
        String kind,
        String name,
        String clientId,
        String issuer,
        boolean verifiesEmail,
        boolean enabled,
        boolean preset,
        boolean hasClientSecret,
        String redirectUri) {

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
