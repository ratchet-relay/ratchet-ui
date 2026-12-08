package com.ratchetrelay.ui.model.auth;

import java.net.URI;
import java.util.Locale;
import java.util.Optional;

/**
 * The logo a sign-in button shows for a provider, for display only: never a kind of its own. Google
 * is an OIDC method; it shows Google's logo when its issuer is {@code accounts.google.com},
 * whatever its name.
 */
public enum ProviderLogo {
  /** A GitHub method. */
  GITHUB,
  /** An OIDC method whose issuer is Google's. */
  GOOGLE,
  /** Any other OIDC method (the key icon). */
  OIDC;

  private static final String GOOGLE_HOST = "accounts.google.com";

  /**
   * @param method the method
   * @return its logo, or empty for local accounts and passkeys (not providers)
   */
  public static Optional<ProviderLogo> of(LoginMethod method) {
    return switch (method.kind()) {
      case GITHUB -> Optional.of(GITHUB);
      case OIDC -> Optional.of(isGoogle(method.issuer().orElse(null)) ? GOOGLE : OIDC);
      case LOCAL, PASSKEY -> Optional.empty();
    };
  }

  private static boolean isGoogle(String issuer) {
    if (issuer == null) {
      return false;
    }

    try {
      String host = URI.create(issuer.strip()).getHost();
      return host != null && host.toLowerCase(Locale.ROOT).equals(GOOGLE_HOST);
    } catch (IllegalArgumentException e) {
      return false;
    }
  }
}
