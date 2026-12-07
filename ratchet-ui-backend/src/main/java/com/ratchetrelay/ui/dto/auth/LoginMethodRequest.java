package com.ratchetrelay.ui.dto.auth;

import com.ratchetrelay.ui.model.auth.LoginMethodChange;
import org.jspecify.annotations.Nullable;

/**
 * A login method to add or change (the wizard's authentication step, {@code /api/admin/providers}).
 * {@code kind}: oidc, github or local (fixed after create). {@code slug}: default from the name
 * (oidc), {@code github}, {@code local}; fixed after create. A change leaves out what stays; a
 * client secret left out stays.
 */
public record LoginMethodRequest(
    @Nullable String kind,
    @Nullable String slug,
    @Nullable String name,
    @Nullable String clientId,
    @Nullable String clientSecret,
    @Nullable String issuer,
    @Nullable Boolean verifiesEmail,
    @Nullable Boolean enabled) {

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
