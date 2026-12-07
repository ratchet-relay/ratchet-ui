package com.ratchetrelay.ui.dto.auth;

import com.ratchetrelay.ui.model.auth.LoginMethodChange;

/**
 * A login method to add or change (the wizard's authentication step, {@code /api/admin/providers}).
 * {@code kind}: oidc, github or local (fixed after create). {@code slug}: default from the name
 * (oidc), {@code github}, {@code local}; fixed after create. A change leaves out what stays; a
 * client secret left out stays.
 */
public record LoginMethodRequest(
        String kind,
        String slug,
        String name,
        String clientId,
        String clientSecret,
        String issuer,
        Boolean verifiesEmail,
        Boolean enabled) {

    /**
     * @return the change, without kind and slug
     */
    public LoginMethodChange.Builder change() {
        return LoginMethodChange.builder()
                .displayName(name)
                .clientId(clientId)
                .clientSecret(clientSecret)
                .issuer(issuer)
                .verifiesEmail(verifiesEmail)
                .enabled(enabled);
    }

    @Override
    public String toString() {
        return "LoginMethodRequest{kind="
                + kind
                + ", slug="
                + slug
                + ", clientSecret="
                + (clientSecret == null ? "none" : "(hidden)")
                + "}";
    }
}
