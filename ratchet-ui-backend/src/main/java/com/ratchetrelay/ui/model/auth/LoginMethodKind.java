package com.ratchetrelay.ui.model.auth;

import java.util.Locale;

/** The kinds of login method. */
public enum LoginMethodKind {
    /**
     * Any OpenID Connect provider, by issuer (Google, Microsoft Entra for one tenant, Okta,
     * Keycloak...).
     */
    OIDC,
    /** GitHub: plain OAuth2, the user from its API. */
    GITHUB,
    /** User names and passwords kept by the UI. */
    LOCAL,
    /**
     * Passkeys enrolled by signed-in users (U3a); never the only method: an account must exist
     * first.
     */
    PASSKEY;

    /**
     * @return the stored form, lower case
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Reads the stored form.
     *
     * @param id the stored form
     * @return the kind
     * @throws IllegalArgumentException when unknown
     */
    public static LoginMethodKind fromId(String id) {
        for (LoginMethodKind k : values()) {
            if (k.id().equals(id)) {
                return k;
            }
        }

        throw new IllegalArgumentException(
                "unknown login method kind \"" + id + "\": oidc, github, local or passkey");
    }
}
