package com.ratchetrelay.ui.crypto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.TestSoftHsm;
import com.ratchetrelay.ui.exception.IssuerUnavailableException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.security.Signature;
import java.time.Clock;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentVerifierProviderBuilder;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;
import org.junit.jupiter.api.Test;

/**
 * Issuer keys on a PKCS#11 token (SoftHSM2, {@link TestSoftHsm}): made on the token and never
 * leaving it, a CSR signed with one, found again by label from a new object for the token (as after
 * a restart), and the refusals: another key under the label, no key by it, a label taken, a PIN the
 * token refuses (not tried again), a library that is not there. Skipped, with a message, without
 * SoftHSM2.
 */
public class Pkcs11TokenIT {

  private static final SecureRandom RANDOM = new SecureRandom();

  @Test
  void keysStayOnTheTokenAndOpenAgainByLabel() throws Exception {
    TestSoftHsm.Token softHsm = TestSoftHsm.token();
    Pkcs11Token token = softHsm.open();
    String label = "test-" + System.nanoTime();
    Pkcs11IssuerKey made = token.make(label);
    assertEquals(label, made.label());
    assertNull(made.handle().getEncoded(), "the private key has no encoded form: it stays put");

    // A CSR signed on the token checks with the key's public key.
    String pem = new CertificateMinter(Clock.systemUTC(), RANDOM).csr(made, "prod");
    PKCS10CertificationRequest csr = TestIssuerChains.parse(pem);
    assertTrue(
        csr.isSignatureValid(new JcaContentVerifierProviderBuilder().build(made.publicKey())));

    // A new object for the token, as the UI makes at each start, finds it by its label.
    Pkcs11IssuerKey opened = softHsm.open().open(label, made.publicKey());
    byte[] data = "a session certificate".getBytes(StandardCharsets.UTF_8);
    assertTrue(verifies(opened, data, sign(opened, data)));

    // Under the label, another key than the issuer's: refused, never used.
    DatabaseIssuerKey other = DatabaseIssuerKey.generate(RANDOM);
    IssuerUnavailableException wrong =
        assertThrows(IssuerUnavailableException.class, () -> token.open(label, other.publicKey()));
    assertTrue(wrong.getMessage().contains("not the issuer's key"), wrong.getMessage());
    IssuerUnavailableException missing =
        assertThrows(
            IssuerUnavailableException.class, () -> token.open("no-such-key", made.publicKey()));
    assertTrue(missing.getMessage().contains("holds no key no-such-key"), missing.getMessage());
    assertThrows(IssuerUnavailableException.class, () -> token.make(label), "a label taken");
  }

  @Test
  void aSignatureThatDoesNotCheckIsRefused() throws Exception {
    Pkcs11Token token = TestSoftHsm.token().open();
    Pkcs11IssuerKey made = token.make("test-" + System.nanoTime());
    // The handle of one key with the public key of another, as a token that swapped them.
    Pkcs11IssuerKey swapped =
        new Pkcs11IssuerKey(
            token, made.label(), made.handle(), DatabaseIssuerKey.generate(RANDOM).publicKey());
    byte[] data = "a session certificate".getBytes(StandardCharsets.UTF_8);
    IssuerUnavailableException e =
        assertThrows(IssuerUnavailableException.class, () -> sign(swapped, data));
    assertTrue(e.getMessage().contains("does not check"), e.getMessage());
  }

  @Test
  void aRefusedPinIsNotTriedAgain() {
    String wrongPin = "000000";
    Pkcs11Token token = TestSoftHsm.spare().open(wrongPin);
    IssuerUnavailableException first =
        assertThrows(IssuerUnavailableException.class, () -> token.make("test-pin"));
    assertTrue(first.getMessage().contains("refused the PIN"), first.getMessage());
    assertFalse(first.getMessage().contains(wrongPin), "never the PIN");
    IssuerUnavailableException again =
        assertThrows(IssuerUnavailableException.class, () -> token.make("test-pin"));
    assertTrue(again.getMessage().contains("not tried again"), again.getMessage());
  }

  @Test
  void aLibraryThatIsNotThere() {
    Pkcs11Token token =
        new Pkcs11Token(Path.of("/nonexistent/libpkcs11.so"), null, 0, TestSoftHsm.PIN);
    IssuerUnavailableException e =
        assertThrows(IssuerUnavailableException.class, () -> token.make("test-none"));
    assertTrue(e.getMessage().contains("cannot load the PKCS#11 library"), e.getMessage());
    // Logged, not thrown, at start.
    token.check();
  }

  private static byte[] sign(IssuerKey key, byte[] data) throws Exception {
    ContentSigner s = key.signer();

    try (OutputStream out = s.getOutputStream()) {
      out.write(data);
    }

    return s.getSignature();
  }

  private static boolean verifies(IssuerKey key, byte[] data, byte[] signature) throws Exception {
    Signature v = Signature.getInstance("SHA256withECDSA");
    v.initVerify(key.publicKey());
    v.update(data);
    return v.verify(signature);
  }
}
