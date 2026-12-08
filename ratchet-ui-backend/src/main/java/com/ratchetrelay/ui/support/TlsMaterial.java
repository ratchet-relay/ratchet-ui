package com.ratchetrelay.ui.support;

import com.ratchetrelay.ui.exception.TlsException;
import com.ratchetrelay.ui.model.setup.TlsCertificate;
import com.ratchetrelay.ui.model.setup.TlsWarning;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.SignatureException;
import java.security.cert.CertPathValidator;
import java.security.cert.CertificateFactory;
import java.security.cert.CertificateParsingException;
import java.security.cert.PKIXParameters;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECKey;
import java.security.interfaces.RSAKey;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.pem.PemContent;
import org.springframework.boot.ssl.pem.PemSslStoreBundle;
import org.springframework.boot.ssl.pem.PemSslStoreDetails;

/**
 * The certificate and key this app serves HTTPS with, read from what two variables hold: PEM, or
 * {@code file:} and an absolute path (the key's file checked as any secret file, {@link
 * SecretReference}). The certificate comes first, then its chain; the key is unencrypted PKCS#8, or
 * RSA PKCS#1, or EC SEC1. Messages name the variables, never what they hold.
 */
public final class TlsMaterial {

  /** How long before its end a certificate is said to expire soon. */
  public static final Duration EXPIRES_SOON = Duration.ofDays(30);

  /** The largest certificate file read: a chain is a few kilobytes. */
  private static final long MAX_CERTIFICATE_BYTES = 64 * 1024;

  private final List<X509Certificate> chain;
  private final SslBundle bundle;

  private TlsMaterial(List<X509Certificate> chain, SslBundle bundle) {
    this.chain = List.copyOf(chain);
    this.bundle = bundle;
  }

  /**
   * Reads and checks a certificate and its key: both readable, and the key the certificate's. Their
   * dates are not checked here ({@link #checkDates}).
   *
   * @param certificateName the variable holding the certificate, for messages
   * @param certificateValue what it holds, not blank
   * @param keyName the variable holding the key, for messages
   * @param keyValue what it holds, not blank
   * @return the material
   * @throws TlsException CERTIFICATE_INVALID, INVALID_KEY or KEY_MISMATCH
   */
  public static TlsMaterial load(
      String certificateName, String certificateValue, String keyName, String keyValue) {
    String certificatePem = certificateText(certificateName, certificateValue.strip());
    String keyPem = keyText(keyName, keyValue.strip());
    List<X509Certificate> chain = certificates(certificateName, certificatePem);
    PrivateKey key = privateKey(keyName, keyPem);
    checkPair(key, chain.get(0).getPublicKey(), certificateName, keyName);
    PemSslStoreDetails details =
        PemSslStoreDetails.forCertificates(certificatePem).withPrivateKey(keyPem);
    SslBundle bundle = SslBundle.of(new PemSslStoreBundle(details, null));
    return new TlsMaterial(chain, bundle);
  }

  /**
   * @return the certificate, then its chain
   */
  public List<X509Certificate> chain() {
    return chain;
  }

  /**
   * @return the bundle Tomcat serves
   */
  public SslBundle bundle() {
    return bundle;
  }

  /**
   * Checks that the certificate is valid now.
   *
   * @param now the time
   * @throws TlsException CERTIFICATE_EXPIRED or NOT_YET_VALID
   */
  public void checkDates(Instant now) {
    X509Certificate leaf = chain.get(0);

    if (now.isAfter(leaf.getNotAfter().toInstant())) {
      throw new TlsException(
          TlsException.Reason.CERTIFICATE_EXPIRED,
          "the certificate expired on " + leaf.getNotAfter().toInstant());
    }

    if (now.isBefore(leaf.getNotBefore().toInstant())) {
      throw new TlsException(
          TlsException.Reason.NOT_YET_VALID,
          "the certificate is valid from " + leaf.getNotBefore().toInstant());
    }
  }

  /**
   * The certificate as the TLS step shows it, with its warnings.
   *
   * @param now the time
   * @return the description
   */
  public TlsCertificate describe(Instant now) {
    X509Certificate leaf = chain.get(0);
    boolean selfSigned = selfSigned(leaf);
    List<TlsWarning> warnings = new ArrayList<>();

    if (selfSigned) {
      warnings.add(TlsWarning.SELF_SIGNED);
    } else if (!publiclyTrusted(chain)) {
      warnings.add(TlsWarning.PRIVATE_ISSUER);
    }

    if (now.plus(EXPIRES_SOON).isAfter(leaf.getNotAfter().toInstant())) {
      warnings.add(TlsWarning.EXPIRES_SOON);
    }

    return TlsCertificate.builder()
        .subject(leaf.getSubjectX500Principal().getName())
        .names(names(leaf))
        .issuer(leaf.getIssuerX500Principal().getName())
        .selfSigned(selfSigned)
        .validity(leaf.getNotBefore().toInstant(), leaf.getNotAfter().toInstant())
        .warnings(warnings)
        .build();
  }

  @Override
  public String toString() {
    return "TlsMaterial{subject=" + chain.get(0).getSubjectX500Principal().getName() + "}";
  }

  private static String certificateText(String name, String value) {
    if (!SecretReference.isFile(value)) {
      return value;
    }

    Path file;

    try {
      file = SecretReference.path(name, value);
    } catch (IllegalStateException e) {
      throw new TlsException(TlsException.Reason.CERTIFICATE_INVALID, e.getMessage());
    }

    try {
      if (!Files.isRegularFile(file) || Files.size(file) > MAX_CERTIFICATE_BYTES) {
        throw new TlsException(
            TlsException.Reason.CERTIFICATE_INVALID,
            name + ": " + file + " is not a certificate file (missing, or over 64 KiB)");
      }

      return Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new TlsException(
          TlsException.Reason.CERTIFICATE_INVALID, name + ": " + file + " cannot be read");
    }
  }

  private static String keyText(String name, String value) {
    try {
      return SecretReference.resolve(name, value);
    } catch (IllegalStateException e) {
      throw new TlsException(TlsException.Reason.INVALID_KEY, e.getMessage());
    }
  }

  private static List<X509Certificate> certificates(String name, String pem) {
    List<X509Certificate> chain;

    try {
      chain = PemContent.of(pem).getCertificates();
    } catch (RuntimeException e) {
      chain = List.of();
    }

    if (chain == null || chain.isEmpty()) {
      throw new TlsException(
          TlsException.Reason.CERTIFICATE_INVALID,
          name + " holds no PEM certificate (-----BEGIN CERTIFICATE-----)");
    }

    return chain;
  }

  private static PrivateKey privateKey(String name, String pem) {
    if (pem.contains("ENCRYPTED PRIVATE KEY")) {
      throw new TlsException(
          TlsException.Reason.INVALID_KEY,
          name + " holds an encrypted key: give it unencrypted (openssl pkey -in key.pem)");
    }

    PrivateKey key;

    try {
      key = PemContent.of(pem).getPrivateKey();
    } catch (RuntimeException e) {
      key = null;
    }

    if (key == null) {
      throw new TlsException(
          TlsException.Reason.INVALID_KEY,
          name + " holds no PEM private key (PKCS#8, RSA or EC, unencrypted)");
    }

    return key;
  }

  private static void checkPair(
      PrivateKey key, PublicKey publicKey, String certName, String keyName) {
    String algorithm =
        switch (publicKey) {
          case ECKey _ -> "SHA256withECDSA";
          case RSAKey _ -> "SHA256withRSA";
          default -> publicKey.getAlgorithm();
        };
    byte[] challenge = new byte[32];
    new SecureRandom().nextBytes(challenge);

    try {
      Signature signer = Signature.getInstance(algorithm);
      signer.initSign(key);
      signer.update(challenge);
      byte[] signature = signer.sign();
      Signature verifier = Signature.getInstance(algorithm);
      verifier.initVerify(publicKey);
      verifier.update(challenge);

      if (verifier.verify(signature)) {
        return;
      }
    } catch (InvalidKeyException | SignatureException e) {
      // a key of another type: no match
    } catch (GeneralSecurityException e) {
      throw new TlsException(
          TlsException.Reason.INVALID_KEY,
          keyName + ": a key of type " + algorithm + " is not taken");
    }

    throw new TlsException(
        TlsException.Reason.KEY_MISMATCH,
        "the key in " + keyName + " does not belong to the certificate in " + certName);
  }

  private static boolean selfSigned(X509Certificate leaf) {
    if (!leaf.getSubjectX500Principal().equals(leaf.getIssuerX500Principal())) {
      return false;
    }

    try {
      leaf.verify(leaf.getPublicKey());
      return true;
    } catch (GeneralSecurityException e) {
      return false;
    }
  }

  /** Whether the chain reaches a CA in the JVM's own trust store (the public CAs). */
  private static boolean publiclyTrusted(List<X509Certificate> chain) {
    try {
      TrustManagerFactory factory =
          TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
      factory.init((KeyStore) null);
      KeyStore anchors = KeyStore.getInstance(KeyStore.getDefaultType());
      anchors.load(null, null);
      int i = 0;

      for (TrustManager m : factory.getTrustManagers()) {
        if (m instanceof X509TrustManager x) {
          for (X509Certificate ca : x.getAcceptedIssuers()) {
            anchors.setCertificateEntry("ca" + i++, ca);
          }
        }
      }

      PKIXParameters parameters = new PKIXParameters(anchors);
      parameters.setRevocationEnabled(false);
      // A root sent with the chain is not part of the path: the trust store holds it.
      List<X509Certificate> path = new ArrayList<>(chain);

      while (path.size() > 1 && selfSigned(path.getLast())) {
        path.removeLast();
      }

      CertificateFactory certificates = CertificateFactory.getInstance("X.509");
      CertPathValidator.getInstance("PKIX")
          .validate(certificates.generateCertPath(path), parameters);
      return true;
    } catch (GeneralSecurityException | IOException e) {
      return false;
    }
  }

  private static List<String> names(X509Certificate leaf) {
    List<String> out = new ArrayList<>();

    try {
      Collection<List<?>> alternatives = leaf.getSubjectAlternativeNames();

      if (alternatives == null) {
        return out;
      }

      for (List<?> entry : alternatives) {
        Object type = entry.get(0);

        // 2: a DNS name; 7: an IP address.
        if (Integer.valueOf(2).equals(type) || Integer.valueOf(7).equals(type)) {
          out.add(entry.get(1).toString());
        }
      }
    } catch (CertificateParsingException e) {
      return out;
    }

    return out;
  }
}
