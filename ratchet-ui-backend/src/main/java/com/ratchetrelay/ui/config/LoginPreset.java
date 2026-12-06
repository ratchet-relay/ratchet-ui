package com.ratchetrelay.ui.config;

/**
 * One login method as a property or environment variable sets it, before checks: {@code
 * ratchet.ui.login.oidc[N].*} ({@code RATCHET_UI_LOGIN_OIDC_N_CLIENTID}) or {@code
 * ratchet.ui.login.github.*}. Bound by Spring through this constructor.
 */
public final class LoginPreset {

    private final String slug;
    private final String name;
    private final String issuer;
    private final String clientId;
    private final String clientSecret;
    private final Boolean verifiesEmail;
    private final Boolean enabled;

    /**
     * @param slug the slug
     * @param name the display name
     * @param issuer the issuer (OIDC)
     * @param clientId the client id
     * @param clientSecret the client secret
     * @param verifiesEmail the "verifies e-mail" switch (OIDC)
     * @param enabled whether enabled; default true
     */
    public LoginPreset(
            String slug,
            String name,
            String issuer,
            String clientId,
            String clientSecret,
            Boolean verifiesEmail,
            Boolean enabled) {
        this.slug = slug;
        this.name = name;
        this.issuer = issuer;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.verifiesEmail = verifiesEmail;
        this.enabled = enabled;
    }

    String slug() {
        return slug;
    }

    String name() {
        return name;
    }

    String issuer() {
        return issuer;
    }

    String clientId() {
        return clientId;
    }

    String clientSecret() {
        return clientSecret;
    }

    Boolean verifiesEmail() {
        return verifiesEmail;
    }

    Boolean enabled() {
        return enabled;
    }

    @Override
    public String toString() {
        return "LoginPreset{slug="
                + slug
                + ", issuer="
                + issuer
                + ", clientSecret="
                + (clientSecret == null ? "none" : "(hidden)")
                + "}";
    }
}
