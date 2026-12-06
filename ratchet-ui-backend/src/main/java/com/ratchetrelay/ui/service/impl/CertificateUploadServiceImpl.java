package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.CertificateInfo;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.certificate.UploadedCertificate;
import com.ratchetrelay.ui.service.CertificateUploadService;
import com.ratchetrelay.ui.support.Pem;
import com.ratchetrelay.ui.support.SpiffeIds;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.SignatureException;
import java.security.UnrecoverableKeyException;
import java.security.cert.Certificate;
import java.security.cert.CertificateParsingException;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECKey;
import java.security.interfaces.EdECKey;
import java.security.interfaces.RSAKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.InvalidParameterSpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The {@link CertificateUploadService}, with the JDK only (X.509, PKCS#8, PKCS#12). */
public final class CertificateUploadServiceImpl implements CertificateUploadService {

    /** The largest upload, all fields together. */
    public static final int MAX_SIZE = 64 * 1024;

    private static final Duration CLOCK_SKEW = Duration.ofMinutes(5);
    private static final String CLIENT_AUTH = "1.3.6.1.5.5.7.3.2";
    private static final int MIN_RSA_BITS = 2048;
    private static final Pattern BEGIN = Pattern.compile("-----BEGIN ([A-Z0-9 ]+)-----");
    private static final String CONVERT =
            "convert it with: openssl pkcs8 -topk8 -nocrypt -in KEY -out KEY.pk8";
    private static final Map<String, String> EC_CURVES =
            Map.of(
                    "1.2.840.10045.3.1.7",
                    "P-256",
                    "secp256r1",
                    "P-256",
                    "1.3.132.0.34",
                    "P-384",
                    "secp384r1",
                    "P-384");

    private final Clock clock;
    private final SecureRandom random;

    /**
     * @param clock the clock (dates)
     * @param random the source of the bytes signed to match key and certificate
     */
    public CertificateUploadServiceImpl(Clock clock, SecureRandom random) {
        this.clock = clock;
        this.random = random;
    }

    @Override
    public UploadedCertificate check(CertificateUpload upload) {
        if (upload.size() > MAX_SIZE) {
            throw invalid("the upload is larger than 64 KiB");
        }

        List<X509Certificate> chain;
        PrivateKey key;

        if (upload.format() == CertificateUpload.Format.PEM) {
            chain = Pem.certificates(upload.certificate().orElse(""), "certificate");
            key = pemKey(upload.privateKey().orElse(""));
        } else {
            KeyStore.PrivateKeyEntry entry =
                    pkcs12(upload.pkcs12Bytes().orElseThrow(), upload.password().orElseThrow());
            List<X509Certificate> c = new ArrayList<>();

            for (Certificate cert : entry.getCertificateChain()) {
                if (!(cert instanceof X509Certificate x)) {
                    throw invalid("the PKCS#12 chain holds a certificate that is not X.509");
                }

                c.add(x);
            }

            chain = c;
            key = entry.getPrivateKey();
        }

        X509Certificate leaf = chain.get(0);
        String algorithm = keyAlgorithm(leaf.getPublicKey());
        checkPair(key, leaf.getPublicKey());
        String spiffeId =
                SpiffeIds.principal(leaf)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NO_SPIFFE_ID,
                                        "the certificate has no SPIFFE ID the server takes as a principal: "
                                                + "a URI name spiffe://<domain>/<path>, printable, at most 2048 bytes, not under /node/"));
        checkDates(leaf);
        checkClientAuth(leaf);
        CertificateInfo info =
                CertificateInfo.builder()
                        .spiffeId(spiffeId)
                        .subject(leaf.getSubjectX500Principal().getName())
                        .issuer(leaf.getIssuerX500Principal().getName())
                        .serialNumber(leaf.getSerialNumber().toString(16))
                        .notBefore(leaf.getNotBefore().toInstant())
                        .notAfter(leaf.getNotAfter().toInstant())
                        .fingerprintSha256(fingerprint(leaf))
                        .chainLength(chain.size())
                        .keyAlgorithm(algorithm)
                        .build();
        return new UploadedCertificate(chain, key, info);
    }

    /**
     * SHA-256 of a certificate's DER, lower-case hex.
     *
     * @param cert the certificate
     * @return the fingerprint
     */
    public static String fingerprint(X509Certificate cert) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 of a certificate", e);
        }
    }

    /**
     * The key type as the UI shows it; refuses the types the UI does not take.
     *
     * @param key the leaf's public key
     * @return {@code EC P-256}, {@code EC P-384}, {@code RSA <bits>} or {@code Ed25519}
     * @throws RefusedException CERTIFICATE_INVALID for another type
     */
    public static String keyAlgorithm(PublicKey key) {
        if (key instanceof ECKey ec) {
            String curve = curve(ec);

            if (curve == null) {
                throw invalid(
                        "the EC key is on a curve the UI does not take: P-256 and P-384 only");
            }

            return "EC " + curve;
        }

        if (key instanceof RSAKey rsa) {
            int bits = rsa.getModulus().bitLength();

            if (bits < MIN_RSA_BITS) {
                throw invalid("the RSA key has " + bits + " bits: 2048 or more are needed");
            }

            return "RSA " + bits;
        }

        if (key instanceof EdECKey ed && "Ed25519".equalsIgnoreCase(ed.getParams().getName())) {
            return "Ed25519";
        }

        throw invalid(
                "the key type "
                        + key.getAlgorithm()
                        + " is not taken: EC P-256 or P-384, RSA, Ed25519");
    }

    private static String curve(ECKey ec) {
        try {
            AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
            parameters.init(ec.getParams());
            String name = parameters.getParameterSpec(ECGenParameterSpec.class).getName();
            return EC_CURVES.get(name);
        } catch (NoSuchAlgorithmException | InvalidParameterSpecException e) {
            return null;
        }
    }

    private PrivateKey pemKey(String text) {
        List<String> labels = new ArrayList<>();
        Matcher m = BEGIN.matcher(text);

        while (m.find()) {
            labels.add(m.group(1));
        }

        if (labels.contains("ENCRYPTED PRIVATE KEY")) {
            throw invalid("the private key is encrypted (BEGIN ENCRYPTED PRIVATE KEY); " + CONVERT);
        }

        if (labels.contains("EC PRIVATE KEY") || labels.contains("RSA PRIVATE KEY")) {
            throw invalid("the private key is not PKCS#8 (BEGIN PRIVATE KEY); " + CONVERT);
        }

        List<Pem.Block> keys = new ArrayList<>();

        for (Pem.Block b : Pem.blocks(text, "privateKey")) {
            if (b.label().equals("PRIVATE KEY")) {
                keys.add(b);
            } else {
                Arrays.fill(b.der(), (byte) 0);
            }
        }

        if (keys.size() != 1) {
            for (Pem.Block b : keys) {
                Arrays.fill(b.der(), (byte) 0);
            }

            throw invalid(
                    "privateKey: exactly one unencrypted PKCS#8 key (-----BEGIN PRIVATE KEY-----) is needed");
        }

        byte[] der = keys.get(0).der();

        try {
            return pkcs8(der);
        } finally {
            Arrays.fill(der, (byte) 0);
        }
    }

    /**
     * A PKCS#8 key of a type the UI takes.
     *
     * @param der the DER; the caller wipes it
     * @return the key
     */
    public static PrivateKey pkcs8(byte[] der) {
        for (String algorithm : List.of("EC", "RSA", "Ed25519")) {
            try {
                return KeyFactory.getInstance(algorithm)
                        .generatePrivate(new PKCS8EncodedKeySpec(der));
            } catch (InvalidKeySpecException | NoSuchAlgorithmException | ClassCastException e) {
                // the next type
            }
        }

        throw invalid("the private key is not an EC, RSA or Ed25519 PKCS#8 key");
    }

    private static KeyStore.PrivateKeyEntry pkcs12(byte[] bytes, char[] password) {
        KeyStore store;

        try {
            store = KeyStore.getInstance("PKCS12");
            store.load(new ByteArrayInputStream(bytes), password);
        } catch (IOException e) {
            if (e.getCause() instanceof UnrecoverableKeyException
                    || e.getCause() instanceof javax.crypto.BadPaddingException) {
                throw invalid("the PKCS#12 password is wrong");
            }

            throw invalid("the PKCS#12 file cannot be read (or its password is wrong)");
        } catch (GeneralSecurityException e) {
            throw invalid("the PKCS#12 file cannot be read");
        }

        try {
            List<String> keyAliases = new ArrayList<>();

            for (String alias : Collections.list(store.aliases())) {
                if (store.isKeyEntry(alias)) {
                    keyAliases.add(alias);
                }
            }

            if (keyAliases.size() != 1) {
                throw invalid(
                        "the PKCS#12 file must hold exactly one key with its certificate, not "
                                + keyAliases.size());
            }

            KeyStore.Entry entry =
                    store.getEntry(keyAliases.get(0), new KeyStore.PasswordProtection(password));

            if (!(entry instanceof KeyStore.PrivateKeyEntry pk)
                    || pk.getCertificateChain() == null
                    || pk.getCertificateChain().length == 0) {
                throw invalid("the PKCS#12 key has no certificate chain");
            }

            return pk;
        } catch (UnrecoverableKeyException e) {
            throw invalid("the PKCS#12 password is wrong");
        } catch (GeneralSecurityException e) {
            throw invalid("the PKCS#12 key cannot be read");
        }
    }

    private void checkPair(PrivateKey key, PublicKey publicKey) {
        String algorithm =
                switch (publicKey) {
                    case ECKey _ -> "SHA256withECDSA";
                    case RSAKey _ -> "SHA256withRSA";
                    default -> "Ed25519";
                };
        byte[] challenge = new byte[32];
        random.nextBytes(challenge);

        try {
            Signature signer = Signature.getInstance(algorithm);
            signer.initSign(key);
            signer.update(challenge);
            byte[] signature = signer.sign();
            Signature verifier = Signature.getInstance(algorithm);
            verifier.initVerify(publicKey);
            verifier.update(challenge);

            if (!verifier.verify(signature)) {
                throw mismatch();
            }
        } catch (InvalidKeyException | SignatureException e) {
            throw mismatch();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(algorithm, e);
        }
    }

    private void checkDates(X509Certificate leaf) {
        Instant now = clock.instant();

        if (!leaf.getNotAfter().toInstant().isAfter(now)) {
            throw new RefusedException(
                    RefusedException.Reason.EXPIRED,
                    "the certificate expired at " + leaf.getNotAfter().toInstant());
        }

        if (leaf.getNotBefore().toInstant().isAfter(now.plus(CLOCK_SKEW))) {
            throw new RefusedException(
                    RefusedException.Reason.NOT_YET_VALID,
                    "the certificate is valid from " + leaf.getNotBefore().toInstant());
        }
    }

    private static void checkClientAuth(X509Certificate leaf) {
        List<String> usages;

        try {
            usages = leaf.getExtendedKeyUsage();
        } catch (CertificateParsingException e) {
            throw invalid("the certificate's extended key usage cannot be read");
        }

        if (usages != null && !usages.contains(CLIENT_AUTH)) {
            throw invalid(
                    "the certificate's extended key usage does not allow client authentication (clientAuth)");
        }
    }

    private static RefusedException mismatch() {
        return new RefusedException(
                RefusedException.Reason.KEY_MISMATCH,
                "the private key does not belong to the certificate (the first one in the chain)");
    }

    private static RefusedException invalid(String message) {
        return new RefusedException(RefusedException.Reason.CERTIFICATE_INVALID, message);
    }
}
