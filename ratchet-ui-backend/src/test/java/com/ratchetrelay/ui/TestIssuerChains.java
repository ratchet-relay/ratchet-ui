package com.ratchetrelay.ui;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralSubtree;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.asn1.x509.NameConstraints;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaContentVerifierProviderBuilder;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;
import org.bouncycastle.pkcs.PKCSException;
import org.bouncycastle.pkcs.jcajce.JcaPKCS10CertificationRequest;

/**
 * Signs an issuer's CSR in tests as {@code rr_certgen intermediate} does (Bouncy Castle): a client
 * CA, and an intermediate under it for a given public key, with each extension changeable to make a
 * chain the UI must refuse.
 */
public final class TestIssuerChains {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern CSR =
            Pattern.compile(
                    "-----BEGIN CERTIFICATE REQUEST-----([A-Za-z0-9+/=\\s]+)-----END CERTIFICATE"
                            + " REQUEST-----");

    private TestIssuerChains() {}

    /** A CA: its key and self-signed certificate. */
    public record Ca(KeyPair key, X509Certificate certificate) {}

    /**
     * A self-signed client CA, EC P-256, valid from a day ago.
     *
     * @param cn its common name
     * @param validity how long from now it lasts
     * @return the CA
     */
    public static Ca clientCa(String cn, Duration validity) {
        return clientCa(cn, validity, null);
    }

    /**
     * A self-signed client CA, EC P-256, valid from a day ago, with a path length.
     *
     * @param cn its common name
     * @param validity how long from now it lasts
     * @param pathLength its path length, or null for none
     * @return the CA
     */
    public static Ca clientCa(String cn, Duration validity, Integer pathLength) {
        KeyPair key = keyPair();
        Instant now = Instant.now();
        X509v3CertificateBuilder b =
                new JcaX509v3CertificateBuilder(
                        new X500Name("CN=" + cn),
                        serial(),
                        Date.from(now.minus(Duration.ofDays(1))),
                        Date.from(now.plus(validity)),
                        new X500Name("CN=" + cn),
                        key.getPublic());

        try {
            b.addExtension(
                    Extension.basicConstraints,
                    true,
                    pathLength == null
                            ? new BasicConstraints(true)
                            : new BasicConstraints(pathLength));
            b.addExtension(
                    Extension.keyUsage,
                    true,
                    new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        return new Ca(key, sign(b, key));
    }

    /**
     * @return a fresh EC P-256 key pair
     */
    public static KeyPair keyPair() {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
            return g.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The public key of a CSR, after checking its signature.
     *
     * @param pem the CSR, PEM
     * @return its public key
     */
    public static PublicKey csrKey(String pem) {
        try {
            JcaPKCS10CertificationRequest request = new JcaPKCS10CertificationRequest(parse(pem));

            if (!request.isSignatureValid(
                    new JcaContentVerifierProviderBuilder().build(request.getPublicKey()))) {
                throw new IllegalStateException("the CSR's signature does not check");
            }

            return request.getPublicKey();
        } catch (GeneralSecurityException | OperatorCreationException | PKCSException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * @param pem a CSR, PEM
     * @return it parsed
     */
    public static PKCS10CertificationRequest parse(String pem) {
        Matcher m = CSR.matcher(pem);

        if (!m.find()) {
            throw new IllegalArgumentException("no CSR in " + pem);
        }

        try {
            return new PKCS10CertificationRequest(Base64.getMimeDecoder().decode(m.group(1)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * An intermediate for a key, as {@code rr_certgen intermediate} makes it.
     *
     * @param ca the client CA
     * @param key the issuer's public key
     * @return a builder, by default: CA with pathlen 0, keyCertSign and cRLSign, clientAuth, no
     *     name constraint, valid from an hour ago for 90 days
     */
    public static Intermediate intermediate(Ca ca, PublicKey key) {
        return new Intermediate(ca, key);
    }

    /**
     * @param certificates certificates
     * @return their PEM text
     */
    public static String pem(X509Certificate... certificates) {
        StringBuilder out = new StringBuilder();

        for (X509Certificate c : certificates) {
            try {
                out.append(TestCertificates.block("CERTIFICATE", c.getEncoded()));
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException(e);
            }
        }

        return out.toString();
    }

    static X509Certificate sign(X509v3CertificateBuilder b, KeyPair by) {
        try {
            return new JcaX509CertificateConverter()
                    .getCertificate(
                            b.build(
                                    new JcaContentSignerBuilder("SHA256withECDSA")
                                            .build(by.getPrivate())));
        } catch (GeneralSecurityException | OperatorCreationException e) {
            throw new IllegalStateException(e);
        }
    }

    static BigInteger serial() {
        return new BigInteger(127, RANDOM).add(BigInteger.ONE);
    }

    /** Builds an intermediate certificate; each setter makes it differ from the tool's. */
    public static final class Intermediate {

        private final Ca ca;
        private final PublicKey key;
        private Integer pathLength = 0;
        private boolean ca2 = true;
        private boolean keyCertSign = true;
        private KeyPurposeId eku = KeyPurposeId.id_kp_clientAuth;
        private String domain;
        private Instant notBefore = Instant.now().minus(Duration.ofHours(1));
        private Instant notAfter = Instant.now().plus(Duration.ofDays(90));
        private KeyPair signer;

        private Intermediate(Ca ca, PublicKey key) {
            this.ca = ca;
            this.key = key;
        }

        /**
         * @param value the path length, or null for none
         * @return this builder
         */
        public Intermediate pathLength(Integer value) {
            this.pathLength = value;
            return this;
        }

        /**
         * @return this builder, making it no CA
         */
        public Intermediate notCa() {
            this.ca2 = false;
            return this;
        }

        /**
         * @return this builder, without keyCertSign
         */
        public Intermediate noKeyCertSign() {
            this.keyCertSign = false;
            return this;
        }

        /**
         * @param value the extended key usage, or null for none
         * @return this builder
         */
        public Intermediate eku(KeyPurposeId value) {
            this.eku = value;
            return this;
        }

        /**
         * @param value the permitted URI domain ({@code --domain}), or null
         * @return this builder
         */
        public Intermediate domain(String value) {
            this.domain = value;
            return this;
        }

        /**
         * @param from the start of validity
         * @param to its end
         * @return this builder
         */
        public Intermediate dates(Instant from, Instant to) {
            this.notBefore = from;
            this.notAfter = to;
            return this;
        }

        /**
         * @param value a key to sign with in place of the CA's (a broken chain)
         * @return this builder
         */
        public Intermediate signedBy(KeyPair value) {
            this.signer = value;
            return this;
        }

        /**
         * @return the intermediate
         */
        public X509Certificate make() {
            X509v3CertificateBuilder b =
                    new JcaX509v3CertificateBuilder(
                            ca.certificate(),
                            serial(),
                            Date.from(notBefore),
                            Date.from(notAfter),
                            new X500Name("CN=ratchet-ui-test"),
                            key);

            try {
                b.addExtension(
                        Extension.basicConstraints,
                        true,
                        !ca2
                                ? new BasicConstraints(false)
                                : pathLength == null
                                        ? new BasicConstraints(true)
                                        : new BasicConstraints(pathLength));
                b.addExtension(
                        Extension.keyUsage,
                        true,
                        new KeyUsage(
                                keyCertSign
                                        ? KeyUsage.keyCertSign | KeyUsage.cRLSign
                                        : KeyUsage.digitalSignature));

                if (eku != null) {
                    b.addExtension(Extension.extendedKeyUsage, false, new ExtendedKeyUsage(eku));
                }

                if (domain != null) {
                    b.addExtension(
                            Extension.nameConstraints,
                            true,
                            new NameConstraints(
                                    new GeneralSubtree[] {
                                        new GeneralSubtree(
                                                new GeneralName(
                                                        GeneralName.uniformResourceIdentifier,
                                                        domain))
                                    },
                                    null));
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }

            return sign(b, signer == null ? ca.key() : signer);
        }

        /**
         * @return the chain to upload: this intermediate, then the CA
         */
        public String chain() {
            return pem(make(), ca.certificate());
        }
    }
}
