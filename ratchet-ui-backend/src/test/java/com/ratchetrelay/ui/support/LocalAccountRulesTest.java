package com.ratchetrelay.ui.support;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.model.auth.ExternalIdentity;
import java.util.Optional;
import org.junit.jupiter.api.Test;

public class LocalAccountRulesTest {

  @Test
  void passwords() {
    assertDoesNotThrow(() -> LocalAccountRules.password("Abcdef1!"));
    assertDoesNotThrow(() -> LocalAccountRules.password("Correct-Horse-9"));
    assertDoesNotThrow(() -> LocalAccountRules.password("Ünïcödé-Pässwörd-1"));
    IllegalArgumentException shortOne =
        assertThrows(IllegalArgumentException.class, () -> LocalAccountRules.password("Abcde1!"));
    assertFalse(shortOne.getMessage().contains("Abcde1!"), "the message never holds the password");
    assertThrows(IllegalArgumentException.class, () -> LocalAccountRules.password(null));

    for (String bad :
        new String[] {
          "abcdefg1!", "ABCDEFG1!", "Abcdefgh!", "Abcdefgh1", "Abcd efg1!", "Ab1!" + "x".repeat(61)
        }) {
      assertThrows(IllegalArgumentException.class, () -> LocalAccountRules.password(bad), bad);
    }

    assertDoesNotThrow(() -> LocalAccountRules.password("Ab1!" + "x".repeat(60)));
    assertThrows(
        IllegalArgumentException.class,
        () -> LocalAccountRules.password("Ab1!" + "é".repeat(35)),
        "74 bytes in UTF-8");
    assertTrue(LocalAccountRules.fits("x".repeat(72)));
  }

  @Test
  void emailsAndNames() {
    assertEquals(
        Optional.of("bob@example.com"), LocalAccountRules.normalizeEmail(" Bob@Example.COM "));
    assertEquals(Optional.empty(), LocalAccountRules.normalizeEmail("bob"));
    assertEquals(Optional.empty(), LocalAccountRules.normalizeEmail("@example.com"));
    assertEquals(Optional.empty(), LocalAccountRules.normalizeEmail("bob@"));
    assertEquals(Optional.empty(), LocalAccountRules.normalizeEmail(null));
    assertEquals("fallback", LocalAccountRules.displayName("  ", "fallback"));
    assertEquals(200, LocalAccountRules.displayName("n".repeat(300), "x").length());
  }

  @Test
  void anIdentityOnlyHasAVerifiedEmailWhenItHasOne() {
    ExternalIdentity none =
        ExternalIdentity.builder("corp", "https://idp", "s").email(null, true).build();
    assertFalse(none.emailVerified());
    ExternalIdentity bad =
        ExternalIdentity.builder("corp", "https://idp", "s").email("not-an-address", true).build();
    assertFalse(bad.emailVerified());
    assertTrue(bad.email().isEmpty());
    ExternalIdentity ok =
        ExternalIdentity.builder("corp", "https://idp", "s").email("A@B.org", true).build();
    assertEquals("a@b.org", ok.email().orElseThrow());
    assertTrue(ok.emailVerified());
  }
}
