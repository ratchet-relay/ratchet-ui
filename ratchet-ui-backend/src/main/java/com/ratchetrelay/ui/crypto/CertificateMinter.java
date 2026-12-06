package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.exception.CryptoException;
import com.ratchetrelay.ui.model.certificate.ClientKey;
import com.ratchetrelay.ui.support.Pem;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.X500NameBuilder;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;
import org.bouncycastle.pkcs.jcajce.JcaPKCS10CertificationRequestBuilder;

/**
 * Makes what an {@link IssuerKey} signs: the certificate request the operator signs as an
 * intermediate CA (u5.md section 2.1), and session certificates (section 3.2).
 */
public final class CertificateMinter {

    /** The subject's CN; informative only, {@code rr_certgen intermediate} sets its own. */
    public static final String SUBJECT_CN = "Ratchet UI issuer";

    /** How far back a session certificate's validity starts, for the servers' clocks. */
    public static final Duration CLOCK_SKEW = Duration.ofMinutes(5);

    /** The longest organization name or common name in a subject (the X.520 upper bound). */
    private static final int MAX_NAME = 64;

    /** The bits of a session certificate's serial number. */
    private static final int SERIAL_BITS = 128;

    private final Clock clock;
    private final SecureRandom random;

    /**
     * @param clock the clock (a session certificate's dates)
     * @param random the source of session keys and serial numbers
     */
    public CertificateMinter(Clock clock, SecureRandom random) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.random = Objects.requireNonNull(random, "random");
    }

    /**
     * The certificate request of an issuer key: subject {@code CN=Ratchet UI issuer, O=<cluster
     * name>}, nothing else requested (the operator's tool sets the extensions), signed by the key.
     *
     * @param key the issuer key
     * @param clusterName the cluster's name
     * @return the request, PEM
     */
    public String csr(IssuerKey key, String clusterName) {
        X500Name subject =
                new X500NameBuilder(BCStyle.INSTANCE)
                        .addRDN(BCStyle.O, cut(clusterName))
                        .addRDN(BCStyle.CN, SUBJECT_CN)
                        .build();
        PKCS10CertificationRequest request =
                new JcaPKCS10CertificationRequestBuilder(subject, key.publicKey())
                        .build(key.signer());

        try {
            return Pem.encode("CERTIFICATE REQUEST", request.getEncoded());
        } catch (IOException e) {
            throw new CryptoException("cannot encode the certificate request", e);
        }
    }

    /**
     * A session certificate: a new EC P-256 key pair, and a certificate for it signed by the issuer
     * key. Subject {@code CN=} the SPIFFE ID's last path segment; its only name the SPIFFE ID (a
     * URI SAN); {@code CA:FALSE} (critical), {@code digitalSignature} (critical), {@code
     * clientAuth}, subject and authority key ids; a positive 128-bit random serial; valid from now
     * less {@link #CLOCK_SKEW}.
     *
     * @param key the issuer key
     * @param intermediate the issuer's certificate (the new certificate's issuer)
     * @param spiffeId the enrolled SPIFFE ID
     * @param notAfter the end of validity, already cut by the caller
     * @return the private key, and the chain: the session certificate, then the intermediate
     */
    public ClientKey sessionCertificate(
            IssuerKey key, X509Certificate intermediate, String spiffeId, Instant notAfter) {
        Instant now = clock.instant();

        if (!notAfter.isAfter(now)) {
            throw new IllegalArgumentException("a session certificate must end after now");
        }

        KeyPair pair = keyPair();
        X500Name subject =
                new X500NameBuilder(BCStyle.INSTANCE).addRDN(BCStyle.CN, cn(spiffeId)).build();

        try {
            JcaX509ExtensionUtils ids = new JcaX509ExtensionUtils();
            X509v3CertificateBuilder b =
                    new JcaX509v3CertificateBuilder(
                            intermediate,
                            serial(),
                            Date.from(now.minus(CLOCK_SKEW)),
                            Date.from(notAfter),
                            subject,
                            pair.getPublic());
            b.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
            b.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.digitalSignature));
            b.addExtension(
                    Extension.extendedKeyUsage,
                    false,
                    new ExtendedKeyUsage(KeyPurposeId.id_kp_clientAuth));
            b.addExtension(
                    Extension.subjectAlternativeName,
                    false,
                    new GeneralNames(
                            new GeneralName(GeneralName.uniformResourceIdentifier, spiffeId)));
            b.addExtension(
                    Extension.subjectKeyIdentifier,
                    false,
                    ids.createSubjectKeyIdentifier(pair.getPublic()));
            b.addExtension(
                    Extension.authorityKeyIdentifier,
                    false,
                    ids.createAuthorityKeyIdentifier(intermediate.getPublicKey()));
            X509Certificate certificate =
                    new JcaX509CertificateConverter().getCertificate(b.build(key.signer()));
            return new ClientKey(pair.getPrivate(), List.of(certificate, intermediate));
        } catch (IOException | GeneralSecurityException e) {
            throw new CryptoException("cannot make a session certificate", e);
        }
    }

    private KeyPair keyPair() {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"), random);
            return g.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("an EC P-256 key pair", e);
        }
    }

    private BigInteger serial() {
        BigInteger serial = new BigInteger(SERIAL_BITS, random);

        while (serial.signum() == 0) {
            serial = new BigInteger(SERIAL_BITS, random);
        }

        return serial;
    }

    /** The SPIFFE ID's last path segment, cut to a CN's bound; the ID itself when it has none. */
    private static String cn(String spiffeId) {
        int slash = spiffeId.lastIndexOf('/');
        String last =
                slash >= 0 && slash < spiffeId.length() - 1
                        ? spiffeId.substring(slash + 1)
                        : spiffeId;
        return cut(last);
    }

    /** Cut to 64 characters, and to 64 bytes of UTF-8 as well (whole characters only). */
    private static String cut(String value) {
        String s = value.length() > MAX_NAME ? value.substring(0, MAX_NAME) : value;

        while (s.getBytes(StandardCharsets.UTF_8).length > MAX_NAME) {
            s = s.substring(0, s.offsetByCodePoints(s.length(), -1));
        }

        return s;
    }
}
