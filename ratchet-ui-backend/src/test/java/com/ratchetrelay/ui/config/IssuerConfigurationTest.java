package com.ratchetrelay.ui.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.crypto.Pkcs11Token;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The PKCS#11 token from {@code ratchet.ui.issuer.pkcs11.*}: none without a library; settings that
 * cannot be right stop the start, never naming the PIN.
 */
class IssuerConfigurationTest {

  private static final String LIBRARY = "/opt/hsm/libpkcs11.so";

  @Test
  void noLibraryNoToken() {
    assertTrue(token(null, null, null, "1234").isEmpty());
    assertTrue(token("  ", null, null, "1234").isEmpty());
  }

  @Test
  void bySlotOrByIndex() {
    assertEquals(
        "library /opt/hsm/libpkcs11.so, slot 1871281375",
        token(LIBRARY, "1871281375", null, "1234").orElseThrow().where());
    assertEquals(
        "library /opt/hsm/libpkcs11.so, slot index 2",
        token(LIBRARY, null, "2", "1234").orElseThrow().where());
    assertEquals(
        "library /opt/hsm/libpkcs11.so, slot index 0",
        token(LIBRARY, null, null, "file:/run/secrets/pin").orElseThrow().where(),
        "index 0 by default");
  }

  @Test
  void settingsThatCannotBeRightStopTheStart() {
    refused("must be an absolute path", "lib/pkcs11.so", null, null, "1234");
    refused("must be an absolute path", "/opt/hsm/\"lib.so", null, null, "1234");
    refused("RATCHET_UI_ISSUER_PKCS11_PIN is needed", LIBRARY, null, null, null);
    refused("RATCHET_UI_ISSUER_PKCS11_PIN is needed", LIBRARY, null, null, " ");
    refused("not both", LIBRARY, "1", "0", "1234");
    refused("must be a number", LIBRARY, "one", null, "1234");
    refused("must be a number", LIBRARY, null, "-1", "1234");
    refused("too large", LIBRARY, null, "4294967296", "1234");
  }

  private static Optional<Pkcs11Token> token(
      String library, String slot, String slotListIndex, String pin) {
    return IssuerConfiguration.pkcs11Token(
        new RatchetUiConfiguration.Issuer.Pkcs11(library, slot, slotListIndex, pin));
  }

  private static void refused(
      String why, String library, String slot, String slotListIndex, String pin) {
    IllegalStateException e =
        assertThrows(IllegalStateException.class, () -> token(library, slot, slotListIndex, pin));
    assertTrue(e.getMessage().startsWith("Cannot start: "), e.getMessage());
    assertTrue(e.getMessage().contains(why), e.getMessage());

    if (pin != null && !pin.isBlank()) {
      assertFalse(e.getMessage().contains(pin), "never the PIN");
    }
  }
}
