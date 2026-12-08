package com.ratchetrelay.ui.model.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

public class ProviderLogoTest {

  @ParameterizedTest
  @CsvSource({
    "https://accounts.google.com, GOOGLE",
    "https://Accounts.Google.com/, GOOGLE",
    "https://login.example.com, OIDC",
    "https://accounts.google.com.example.com, OIDC",
    "https://example.com/accounts.google.com, OIDC",
    "not a url, OIDC"
  })
  void oidcByIssuerHost(String issuer, ProviderLogo logo) {
    LoginMethod m =
        LoginMethod.builder("corp", LoginMethodKind.OIDC, "Corp").issuer(issuer).build();
    assertEquals(Optional.of(logo), ProviderLogo.of(m));
  }

  @Test
  void nameDoesNotMakeGoogle() {
    LoginMethod m =
        LoginMethod.builder("google", LoginMethodKind.OIDC, "Google")
            .issuer("https://login.example.com")
            .build();
    assertEquals(Optional.of(ProviderLogo.OIDC), ProviderLogo.of(m));
  }

  @Test
  void githubAndNonProviders() {
    assertEquals(
        Optional.of(ProviderLogo.GITHUB),
        ProviderLogo.of(LoginMethod.builder("github", LoginMethodKind.GITHUB, "GitHub").build()));
    assertTrue(
        ProviderLogo.of(LoginMethod.builder("local", LoginMethodKind.LOCAL, "Local").build())
            .isEmpty());
    assertTrue(
        ProviderLogo.of(LoginMethod.builder("passkey", LoginMethodKind.PASSKEY, "Passkey").build())
            .isEmpty());
  }
}
