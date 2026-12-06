package com.ratchetrelay.ui;

import static com.ratchetrelay.ui.RunningUi.expect;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import tools.jackson.databind.JsonNode;

/**
 * The browser's half of an enrollment (u5.md section 3.1) in tests: users' certificates under a
 * given CA, and the challenge signed as WebCrypto signs it (ECDSA as {@code r||s}, Ed25519, RSA
 * PKCS#1 v1.5 with SHA-256).
 */
public final class TestEnrollments {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    private TestEnrollments() {}

    /** A user's certificate and key; the chain is the leaf, then any CA given. */
    public record Leaf(KeyPair key, List<X509Certificate> chain) {

        /**
         * @return the chain, PEM
         */
        public String pem() {
            return TestIssuerChains.pem(chain.toArray(new X509Certificate[0]));
        }
    }

    /**
     * A user's certificate under a CA.
     *
     * @param ca the CA that signs it
     * @param spiffeId its SPIFFE ID (a URI SAN), or null for none
     * @return a builder, by default: EC P-256, {@code clientAuth}, valid from an hour ago for 30
     *     days, the chain the leaf alone
     */
    public static LeafBuilder leaf(TestIssuerChains.Ca ca, String spiffeId) {
        return new LeafBuilder(ca.certificate(), ca.key(), spiffeId);
    }

    /**
     * A key pair of a type the UI takes.
     *
     * @param algorithm {@code EC P-256}, {@code EC P-384}, {@code Ed25519} or {@code RSA}
     * @return the pair
     */
    public static KeyPair keyPair(String algorithm) {
        try {
            KeyPairGenerator g;

            switch (algorithm) {
                case "EC P-256" -> {
                    g = KeyPairGenerator.getInstance("EC");
                    g.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
                }
                case "EC P-384" -> {
                    g = KeyPairGenerator.getInstance("EC");
                    g.initialize(new ECGenParameterSpec("secp384r1"), RANDOM);
                }
                case "Ed25519" -> g = KeyPairGenerator.getInstance("Ed25519");
                case "RSA" -> {
                    g = KeyPairGenerator.getInstance("RSA");
                    g.initialize(2048, RANDOM);
                }
                default -> throw new IllegalArgumentException(algorithm);
            }

            return g.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Signs bytes as WebCrypto does.
     *
     * @param key the private key
     * @param data the bytes
     * @return the signature, base64url
     */
    public static String sign(PrivateKey key, byte[] data) {
        String algorithm =
                switch (key) {
                    case ECKey ec ->
                            ec.getParams().getCurve().getField().getFieldSize() == 384
                                    ? "SHA384withECDSAinP1363Format"
                                    : "SHA256withECDSAinP1363Format";
                    default -> key.getAlgorithm().equals("RSA") ? "SHA256withRSA" : "Ed25519";
                };
        return sign(key, data, algorithm);
    }

    /**
     * Signs bytes with a named algorithm.
     *
     * @param key the private key
     * @param data the bytes
     * @param algorithm the JDK's name
     * @return the signature, base64url
     */
    public static String sign(PrivateKey key, byte[] data, String algorithm) {
        try {
            Signature s = Signature.getInstance(algorithm);
            s.initSign(key);
            s.update(data);
            return B64.encodeToString(s.sign());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Asks for a challenge.
     *
     * @param b the browser
     * @param clusterId the cluster
     * @return the answer (201)
     */
    public static JsonNode challenge(RunningUi.Browser b, long clusterId) {
        return expect(201, b.post("/api/clusters/" + clusterId + "/certificate/challenge", ""))
                .json();
    }

    /**
     * The bytes a challenge asks to sign.
     *
     * @param challenge the challenge's answer
     * @return its bytes
     */
    public static byte[] bytes(JsonNode challenge) {
        return Base64.getUrlDecoder().decode(challenge.get("challenge").asString());
    }

    /**
     * The {@code PUT} body of an enrollment.
     *
     * @param challengeId the challenge's id
     * @param pem the chain
     * @param signature the signature, base64url
     * @return the JSON
     */
    public static String body(String challengeId, String pem, String signature) {
        return "{\"format\":\"enrollment\",\"challengeId\":"
                + ClusterFixture.json(challengeId)
                + ",\"certificate\":"
                + ClusterFixture.json(pem)
                + ",\"signature\":"
                + ClusterFixture.json(signature)
                + "}";
    }

    /**
     * The whole browser side: a challenge, signed with the leaf's key, then the {@code PUT}.
     *
     * @param b the browser
     * @param clusterId the cluster
     * @param leaf the user's certificate and key
     * @return the answer of the {@code PUT}
     */
    public static RunningUi.Reply enroll(RunningUi.Browser b, long clusterId, Leaf leaf) {
        return enroll(b, clusterId, leaf.pem(), leaf.key().getPrivate());
    }

    /**
     * The browser side with a chain and the key that signs.
     *
     * @param b the browser
     * @param clusterId the cluster
     * @param pem the chain
     * @param key the key that signs the challenge
     * @return the answer of the {@code PUT}
     */
    public static RunningUi.Reply enroll(
            RunningUi.Browser b, long clusterId, String pem, PrivateKey key) {
        JsonNode challenge = challenge(b, clusterId);
        return b.put(
                "/api/clusters/" + clusterId + "/certificate",
                body(challenge.get("challengeId").asString(), pem, sign(key, bytes(challenge))));
    }

    /** Builds a user's certificate; each setter makes it differ from a usable one. */
    public static final class LeafBuilder {

        private final X509Certificate issuer;
        private final KeyPair issuerKey;
        private final String spiffeId;
        private final List<X509Certificate> above = new ArrayList<>();
        private String algorithm = "EC P-256";
        private KeyPurposeId eku = KeyPurposeId.id_kp_clientAuth;
        private Instant notBefore = Instant.now().minus(Duration.ofHours(1));
        private Instant notAfter = Instant.now().plus(Duration.ofDays(30));
        private boolean ca;

        private LeafBuilder(X509Certificate issuer, KeyPair issuerKey, String spiffeId) {
            this.issuer = issuer;
            this.issuerKey = issuerKey;
            this.spiffeId = spiffeId;
        }

        /**
         * @param value the key type, as {@link #keyPair(String)} takes it
         * @return this builder
         */
        public LeafBuilder algorithm(String value) {
            this.algorithm = value;
            return this;
        }

        /**
         * @param value the extended key usage, or null for none
         * @return this builder
         */
        public LeafBuilder eku(KeyPurposeId value) {
            this.eku = value;
            return this;
        }

        /**
         * @param from start of validity
         * @param to end of validity
         * @return this builder
         */
        public LeafBuilder dates(Instant from, Instant to) {
            this.notBefore = from;
            this.notAfter = to;
            return this;
        }

        /**
         * @param certificates CAs to put after the leaf in the chain
         * @return this builder
         */
        public LeafBuilder withChain(X509Certificate... certificates) {
            above.addAll(List.of(certificates));
            return this;
        }

        /**
         * @return this builder, making a CA (to sign other leaves)
         */
        public LeafBuilder asCa() {
            this.ca = true;
            return this;
        }

        /**
         * @return the certificate and its key
         */
        public Leaf make() {
            KeyPair key = keyPair(algorithm);
            X509v3CertificateBuilder b =
                    new JcaX509v3CertificateBuilder(
                            issuer,
                            TestIssuerChains.serial(),
                            Date.from(notBefore),
                            Date.from(notAfter),
                            new X500Name("CN=" + (spiffeId == null ? "nobody" : last(spiffeId))),
                            key.getPublic());

            try {
                b.addExtension(Extension.basicConstraints, true, new BasicConstraints(ca));
                b.addExtension(
                        Extension.keyUsage,
                        true,
                        new KeyUsage(
                                ca
                                        ? KeyUsage.keyCertSign | KeyUsage.cRLSign
                                        : KeyUsage.digitalSignature));

                if (eku != null && !ca) {
                    b.addExtension(Extension.extendedKeyUsage, false, new ExtendedKeyUsage(eku));
                }

                if (spiffeId != null) {
                    b.addExtension(
                            Extension.subjectAlternativeName,
                            false,
                            new GeneralNames(
                                    new GeneralName(
                                            GeneralName.uniformResourceIdentifier, spiffeId)));
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }

            List<X509Certificate> chain = new ArrayList<>();
            chain.add(TestIssuerChains.sign(b, issuerKey));
            chain.addAll(above);
            return new Leaf(key, chain);
        }

        private static String last(String spiffeId) {
            return spiffeId.substring(spiffeId.lastIndexOf('/') + 1);
        }
    }
}
