package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.exception.IssuerUnavailableException;
import com.ratchetrelay.ui.support.SecretReference;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.ProviderException;
import java.security.PublicKey;
import java.security.Security;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.Objects;
import javax.security.auth.login.LoginException;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The PKCS#11 token issuer keys may be kept on: an HSM, or a KMS through its PKCS#11 library,
 * reached through the JDK's own provider (SunPKCS11). Keys are made on the token as token objects,
 * sensitive and not extractable, and found again by their label. The token stores a private key
 * with a certificate, so each key gets a self-signed placeholder certificate under the same label;
 * the placeholder's public key is how a reopened key is checked against the issuer's.
 *
 * <p>The provider is loaded and logged in to at first use, and again after a failure; a token that
 * cannot be reached answers {@link IssuerUnavailableException} without stopping the UI. A PIN the
 * token refuses is not tried again until a restart: tokens lock a PIN after a few wrong tries. Keys
 * are never deleted here: a key the UI stops using is left for the operator (the audit log names
 * its label).
 */
public final class Pkcs11Token {

  /** The variable that gives the PIN, named in messages (never the PIN itself). */
  public static final String PIN_VARIABLE = "RATCHET_UI_ISSUER_PKCS11_PIN";

  private static final Logger LOG = LoggerFactory.getLogger(Pkcs11Token.class);
  private static final Instant PLACEHOLDER_END = Instant.parse("9999-12-31T23:59:59Z");

  private final Path library;
  private final String slotLine;
  private final String where;
  private final String pin;
  private Provider provider;
  private KeyStore keyStore;
  private boolean pinRefused;

  /**
   * @param library the absolute path of the token's PKCS#11 library
   * @param slot the slot id, or null to pick by index
   * @param slotListIndex the index among the slots that hold a token, used when {@code slot} is
   *     null
   * @param pin the user PIN as given: the value, or {@code file:} and a path ({@link
   *     SecretReference}); read at each login
   */
  public Pkcs11Token(Path library, Long slot, int slotListIndex, String pin) {
    this.library = Objects.requireNonNull(library, "library");
    this.pin = Objects.requireNonNull(pin, "pin");
    this.slotLine = slot != null ? "slot = " + slot : "slotListIndex = " + slotListIndex;
    this.where =
        "library "
            + library
            + ", "
            + (slot != null ? "slot " + slot : "slot index " + slotListIndex);
  }

  /**
   * @return the library and slot, for logs and messages
   */
  public String where() {
    return where;
  }

  /** Logs in once at start and says how it went; a failure is logged, never thrown. */
  public void check() {
    try {
      keyStore();
      LOG.info("PKCS#11 token for issuer keys: {}, logged in", where);
    } catch (IssuerUnavailableException e) {
      LOG.warn(
          "PKCS#11 token for issuer keys: {}: {}. Clusters whose issuer key is on it answer 503"
              + " until it works.",
          where,
          e.getMessage());
    }
  }

  /**
   * Makes a new EC P-256 key on the token under a label.
   *
   * @param label the label, unique on the token
   * @return the key
   * @throws IssuerUnavailableException the token failed or already holds the label
   */
  public Pkcs11IssuerKey make(String label) {
    KeyStore ks = keyStore();

    try {
      if (ks.containsAlias(label)) {
        throw new IssuerUnavailableException("the PKCS#11 token already holds a key " + label);
      }

      KeyPairGenerator g = KeyPairGenerator.getInstance("EC", provider());
      g.initialize(new ECGenParameterSpec("secp256r1"));
      KeyPair pair = g.generateKeyPair();
      Pkcs11IssuerKey key = new Pkcs11IssuerKey(this, label, pair.getPrivate(), pair.getPublic());
      ks.setKeyEntry(label, pair.getPrivate(), null, new Certificate[] {placeholder(key)});
      LOG.info("Made the issuer key {} on the PKCS#11 token ({})", label, where);
      return key;
    } catch (GeneralSecurityException | ProviderException e) {
      throw failed("cannot make the key " + label + " on the PKCS#11 token", e);
    }
  }

  /**
   * Opens a key made by {@link #make(String)}.
   *
   * @param label its label
   * @param expected the issuer's public key: the key under the label must be this one
   * @return the key
   * @throws IssuerUnavailableException the token failed, holds no key by that label, or another key
   */
  public Pkcs11IssuerKey open(String label, PublicKey expected) {
    KeyStore ks = keyStore();
    Key key;
    Certificate placeholder;

    try {
      key = ks.getKey(label, null);
      placeholder = ks.getCertificate(label);
    } catch (GeneralSecurityException | ProviderException e) {
      throw failed("cannot read the key " + label + " on the PKCS#11 token", e);
    }

    if (!(key instanceof PrivateKey privateKey) || placeholder == null) {
      throw new IssuerUnavailableException(
          "the PKCS#11 token (" + where + ") holds no key " + label);
    }

    if (!Arrays.equals(placeholder.getPublicKey().getEncoded(), expected.getEncoded())) {
      throw new IssuerUnavailableException(
          "the key " + label + " on the PKCS#11 token is not the issuer's key");
    }

    return new Pkcs11IssuerKey(this, label, privateKey, expected);
  }

  /**
   * @return the provider, loaded
   */
  synchronized Provider provider() {
    if (provider == null) {
      try {
        provider = Security.getProvider("SunPKCS11").configure(configuration());
      } catch (ProviderException | IllegalArgumentException e) {
        throw new IssuerUnavailableException(
            "cannot load the PKCS#11 library (" + where + "): " + e.getMessage(), e);
      }
    }

    return provider;
  }

  /**
   * After a failure: logs it, forgets the login (the next use logs in again) and gives the
   * exception to throw.
   *
   * @param message what failed
   * @param cause the cause
   * @return the exception
   */
  synchronized IssuerUnavailableException failed(String message, Exception cause) {
    LOG.warn("{} ({}): {}", message, where, cause.toString());
    keyStore = null;
    return new IssuerUnavailableException(message + ": " + cause.getMessage(), cause);
  }

  /** The token's key store, logged in. */
  private synchronized KeyStore keyStore() {
    if (keyStore != null) {
      return keyStore;
    }

    if (pinRefused) {
      throw pinRefusedException();
    }

    char[] secret = SecretReference.resolve(PIN_VARIABLE, pin).toCharArray();

    try {
      KeyStore ks = KeyStore.getInstance("PKCS11", provider());
      ks.load(null, secret);
      keyStore = ks;
      return ks;
    } catch (IOException e) {
      if (refusedLogin(e)) {
        pinRefused = true;
        LOG.error("The PKCS#11 token ({}) refused the PIN: not tried again until a restart", where);
        throw pinRefusedException();
      }

      throw new IssuerUnavailableException(
          "cannot log in to the PKCS#11 token (" + where + "): " + e.getMessage(), e);
    } catch (GeneralSecurityException | ProviderException e) {
      throw new IssuerUnavailableException(
          "cannot log in to the PKCS#11 token (" + where + "): " + e.getMessage(), e);
    } finally {
      Arrays.fill(secret, '\0');
    }
  }

  /** Whether the token refused the login: a {@link LoginException} somewhere in the causes. */
  private static boolean refusedLogin(Throwable e) {
    for (Throwable t = e; t != null; t = t.getCause()) {
      if (t instanceof LoginException) {
        return true;
      }
    }

    return false;
  }

  private IssuerUnavailableException pinRefusedException() {
    return new IssuerUnavailableException(
        "the PKCS#11 token ("
            + where
            + ") refused the PIN: fix "
            + PIN_VARIABLE
            + " and restart (not tried again before that: tokens lock a PIN after a few wrong"
            + " tries)");
  }

  /** SunPKCS11's configuration: generated EC keys are token objects that never leave it. */
  private String configuration() {
    return """
    --name = RatchetUiIssuer
    library = "%s"
    %s
    attributes(generate, CKO_PRIVATE_KEY, CKK_EC) = {
      CKA_TOKEN = true
      CKA_PRIVATE = true
      CKA_SENSITIVE = true
      CKA_EXTRACTABLE = false
      CKA_SIGN = true
    }
    attributes(generate, CKO_PUBLIC_KEY, CKK_EC) = {
      CKA_TOKEN = true
      CKA_VERIFY = true
    }
    """
        .formatted(library, slotLine);
  }

  /** The self-signed certificate stored with a key: only so the token keeps key and label. */
  private static X509Certificate placeholder(Pkcs11IssuerKey key) throws GeneralSecurityException {
    X500Name name = new X500Name("CN=" + key.label() + ", O=Ratchet UI issuer key placeholder");
    JcaX509v3CertificateBuilder b =
        new JcaX509v3CertificateBuilder(
            name,
            BigInteger.ONE,
            Date.from(Instant.now()),
            Date.from(PLACEHOLDER_END),
            name,
            key.publicKey());

    return new JcaX509CertificateConverter().getCertificate(b.build(key.signer()));
  }
}
