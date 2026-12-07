package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.exception.IssuerUnavailableException;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.ProviderException;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Objects;
import org.bouncycastle.asn1.x509.AlgorithmIdentifier;
import org.bouncycastle.asn1.x9.X9ObjectIdentifiers;
import org.bouncycastle.operator.ContentSigner;

/**
 * An {@link IssuerKey} on a PKCS#11 token ({@link Pkcs11Token}): the private key is a handle, the
 * key itself never leaves the token. SHA-256 is taken here and the token signs the digest with
 * plain ECDSA ({@code CKM_ECDSA}), the mechanism tokens and KMS libraries share (several have no
 * hash-and-sign in parts). Every signature is checked against the issuer's public key before it is
 * used, so a token that holds another key under the label fails here, never in a certificate.
 */
public final class Pkcs11IssuerKey implements IssuerKey {

  private static final String CHECK = "SHA256withECDSA";
  private static final AlgorithmIdentifier ECDSA_SHA256 =
      new AlgorithmIdentifier(X9ObjectIdentifiers.ecdsa_with_SHA256);

  private final Pkcs11Token token;
  private final String label;
  private final PrivateKey privateKey;
  private final PublicKey publicKey;

  /**
   * @param token the token the key is on
   * @param label its label ({@code key_ref})
   * @param privateKey the handle of the private key, EC P-256
   * @param publicKey the issuer's public key
   */
  Pkcs11IssuerKey(Pkcs11Token token, String label, PrivateKey privateKey, PublicKey publicKey) {
    this.token = Objects.requireNonNull(token, "token");
    this.label = Objects.requireNonNull(label, "label");
    this.privateKey = Objects.requireNonNull(privateKey, "privateKey");
    this.publicKey = Objects.requireNonNull(publicKey, "publicKey");
  }

  /**
   * @return the key's label on the token
   */
  public String label() {
    return label;
  }

  /**
   * @return the handle of the private key on the token, for tests (it has no encoded form)
   */
  PrivateKey handle() {
    return privateKey;
  }

  @Override
  public PublicKey publicKey() {
    return publicKey;
  }

  @Override
  public ContentSigner signer() {
    return new DigestThenSign();
  }

  @Override
  public String toString() {
    return "Pkcs11IssuerKey{" + label + "}";
  }

  /**
   * Signs what was written: the digest here, the signature on the token, the check here.
   *
   * @throws IssuerUnavailableException the token failed, or its signature does not check
   */
  private byte[] sign(byte[] data) {
    byte[] signature;

    try {
      byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
      Signature s = Signature.getInstance("NONEwithECDSA", token.provider());
      s.initSign(privateKey);
      s.update(digest);
      signature = s.sign();
    } catch (GeneralSecurityException | ProviderException e) {
      throw token.failed("cannot sign with the key " + label + " on the PKCS#11 token", e);
    }

    if (!verifies(data, signature)) {
      throw new IssuerUnavailableException(
          "the PKCS#11 token's signature with the key "
              + label
              + " does not check with the issuer's public key: the key under that label is not"
              + " the issuer's");
    }

    return signature;
  }

  private boolean verifies(byte[] data, byte[] signature) {
    try {
      Signature v = Signature.getInstance(CHECK);
      v.initVerify(publicKey);
      v.update(data);
      return v.verify(signature);
    } catch (GeneralSecurityException e) {
      return false;
    }
  }

  /** One signature (SHA-256 with ECDSA), as Bouncy Castle's builders take it. */
  private final class DigestThenSign implements ContentSigner {

    private final ByteArrayOutputStream written = new ByteArrayOutputStream();

    @Override
    public AlgorithmIdentifier getAlgorithmIdentifier() {
      return ECDSA_SHA256;
    }

    @Override
    public OutputStream getOutputStream() {
      return written;
    }

    @Override
    public byte[] getSignature() {
      return sign(written.toByteArray());
    }
  }
}
