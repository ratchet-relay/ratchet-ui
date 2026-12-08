package com.ratchetrelay.ui;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;

/**
 * TLS server certificates for tests (Bouncy Castle, EC P-256): one from a private test CA, or
 * self-signed, for chosen names and dates; their PEM, and a client context that trusts them.
 */
public final class TestServerCertificates {

  /** A server certificate, its key, and what issued it (itself, when self-signed). */
  public record Issued(X509Certificate certificate, KeyPair key, X509Certificate issuer) {

    /**
     * @return the certificate then its issuer, PEM (the issuer left out when self-signed)
     */
    public String certificatePem() {
      return certificate.equals(issuer)
          ? TestIssuerChains.pem(certificate)
          : TestIssuerChains.pem(certificate, issuer);
    }

    /**
     * @return the key, PKCS#8 PEM
     */
    public String keyPem() {
      return TestCertificates.block("PRIVATE KEY", key.getPrivate().getEncoded());
    }

    /**
     * @return a client context that trusts the issuer only
     */
    public SSLContext trust() {
      try {
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, null);
        store.setCertificateEntry("issuer", issuer);
        TrustManagerFactory f =
            TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        f.init(store);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, f.getTrustManagers(), null);
        return context;
      } catch (GeneralSecurityException e) {
        throw new IllegalStateException(e);
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
  }

  private TestServerCertificates() {}

  /**
   * @return a certificate for {@code localhost}, {@code 127.0.0.1} and {@code ::1} from a new test
   *     CA, valid from a day ago for 90 days
   */
  public static Issued localhost() {
    Instant now = Instant.now();
    return issued(
        now.minus(Duration.ofDays(1)),
        now.plus(Duration.ofDays(90)),
        "localhost",
        "127.0.0.1",
        "::1");
  }

  /**
   * A certificate from a new test CA.
   *
   * @param from valid from
   * @param until valid until
   * @param names its DNS names and IP addresses
   * @return the certificate
   */
  public static Issued issued(Instant from, Instant until, String... names) {
    TestIssuerChains.Ca ca = TestIssuerChains.clientCa("Test TLS CA", Duration.ofDays(400));
    KeyPair key = TestIssuerChains.keyPair();
    X509v3CertificateBuilder b = builder("CN=" + names[0], "CN=Test TLS CA", from, until, key);
    extensions(b, names);
    return new Issued(TestIssuerChains.sign(b, ca.key()), key, ca.certificate());
  }

  /**
   * A self-signed certificate, valid from a day ago for 90 days.
   *
   * @param names its DNS names and IP addresses
   * @return the certificate
   */
  public static Issued selfSigned(String... names) {
    KeyPair key = TestIssuerChains.keyPair();
    Instant now = Instant.now();
    X509v3CertificateBuilder b =
        builder(
            "CN=" + names[0],
            "CN=" + names[0],
            now.minus(Duration.ofDays(1)),
            now.plus(Duration.ofDays(90)),
            key);
    extensions(b, names);
    X509Certificate c = TestIssuerChains.sign(b, key);
    return new Issued(c, key, c);
  }

  private static X509v3CertificateBuilder builder(
      String subject, String issuer, Instant from, Instant until, KeyPair key) {
    return new JcaX509v3CertificateBuilder(
        new X500Name(issuer),
        TestIssuerChains.serial(),
        Date.from(from),
        Date.from(until),
        new X500Name(subject),
        key.getPublic());
  }

  private static void extensions(X509v3CertificateBuilder b, String... names) {
    List<GeneralName> general = new ArrayList<>();

    for (String name : names) {
      boolean ip = name.matches("[0-9.]+") || name.contains(":");
      general.add(new GeneralName(ip ? GeneralName.iPAddress : GeneralName.dNSName, name));
    }

    try {
      b.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
      b.addExtension(
          Extension.extendedKeyUsage, false, new ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth));
      b.addExtension(
          Extension.subjectAlternativeName,
          false,
          new GeneralNames(general.toArray(new GeneralName[0])));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
