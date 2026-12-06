package com.ratchetrelay.ui;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Client certificates for tests, made by the JDK's {@code keytool} (no other tool): self-signed, or
 * signed by a test CA (a chain of two). Gives PEM (chain and PKCS#8 key) and PKCS#12.
 */
public final class TestCertificates {

    /** The PKCS#12 password of every store made here. */
    public static final String PASSWORD = "store-password-123";

    private static final AtomicInteger RUNS = new AtomicInteger();

    private final String keyalg;
    private final String group;
    private final int keysize;
    private final String san;
    private final String eku;
    private final String startdate;
    private final int validity;
    private final boolean signed;

    private TestCertificates(
            String keyalg,
            String group,
            int keysize,
            String san,
            String eku,
            String startdate,
            int validity,
            boolean signed) {
        this.keyalg = keyalg;
        this.group = group;
        this.keysize = keysize;
        this.san = san;
        this.eku = eku;
        this.startdate = startdate;
        this.validity = validity;
        this.signed = signed;
    }

    /**
     * An EC P-256 certificate with a SPIFFE ID, valid 30 days, self-signed.
     *
     * @param spiffeId the URI name, or null for none
     * @return the spec
     */
    public static TestCertificates ec(String spiffeId) {
        return new TestCertificates(
                "EC",
                "secp256r1",
                0,
                spiffeId == null ? null : "uri:" + spiffeId,
                null,
                null,
                30,
                false);
    }

    /**
     * @param alg {@code EC}, {@code RSA} or {@code Ed25519}
     * @param group the curve (EC), or null
     * @param size the RSA size, or 0
     * @return a copy with that key type
     */
    public TestCertificates key(String alg, String group, int size) {
        return new TestCertificates(alg, group, size, san, eku, startdate, validity, signed);
    }

    /**
     * @param value the subject alternative names, keytool's form ({@code uri:...,dns:...})
     * @return a copy
     */
    public TestCertificates san(String value) {
        return new TestCertificates(
                keyalg, group, keysize, value, eku, startdate, validity, signed);
    }

    /**
     * @param value the extended key usage, keytool's form ({@code clientAuth}, {@code serverAuth})
     * @return a copy
     */
    public TestCertificates eku(String value) {
        return new TestCertificates(
                keyalg, group, keysize, san, value, startdate, validity, signed);
    }

    /**
     * @param start keytool's start date ({@code -10d}, {@code +2d})
     * @param days validity in days
     * @return a copy
     */
    public TestCertificates dates(String start, int days) {
        return new TestCertificates(keyalg, group, keysize, san, eku, start, days, signed);
    }

    /**
     * @return a copy signed by a test CA (a chain of two)
     */
    public TestCertificates signedByCa() {
        return new TestCertificates(keyalg, group, keysize, san, eku, startdate, validity, true);
    }

    /**
     * @return the certificate and key
     */
    public Made make() {
        try {
            Path dir = Files.createTempDirectory("test-cert-" + RUNS.incrementAndGet());
            Path store = dir.resolve("leaf.p12");
            List<String> args =
                    new ArrayList<>(
                            List.of(
                                    "-genkeypair",
                                    "-alias",
                                    "leaf",
                                    "-keyalg",
                                    keyalg,
                                    "-dname",
                                    "CN=test-" + RUNS.get()));

            if (group != null) {
                args.addAll(List.of("-groupname", group));
            }

            if (keysize > 0) {
                args.addAll(List.of("-keysize", Integer.toString(keysize)));
            }

            if (!signed) {
                extensions(args);
            }

            args.addAll(
                    List.of(
                            "-validity",
                            Integer.toString(validity),
                            "-storetype",
                            "PKCS12",
                            "-keystore",
                            store.toString(),
                            "-storepass",
                            PASSWORD,
                            "-keypass",
                            PASSWORD));
            keytool(args);
            List<X509Certificate> chain = new ArrayList<>();

            if (signed) {
                Path ca = dir.resolve("ca.p12");
                keytool(
                        List.of(
                                "-genkeypair",
                                "-alias",
                                "ca",
                                "-keyalg",
                                "EC",
                                "-groupname",
                                "secp256r1",
                                "-dname",
                                "CN=Test Clients CA",
                                "-ext",
                                "bc:c",
                                "-validity",
                                "60",
                                "-storetype",
                                "PKCS12",
                                "-keystore",
                                ca.toString(),
                                "-storepass",
                                PASSWORD,
                                "-keypass",
                                PASSWORD));
                Path csr = dir.resolve("leaf.csr");
                keytool(
                        List.of(
                                "-certreq",
                                "-alias",
                                "leaf",
                                "-keystore",
                                store.toString(),
                                "-storepass",
                                PASSWORD,
                                "-file",
                                csr.toString()));
                Path crt = dir.resolve("leaf.crt");
                List<String> sign =
                        new ArrayList<>(
                                List.of(
                                        "-gencert",
                                        "-alias",
                                        "ca",
                                        "-keystore",
                                        ca.toString(),
                                        "-storepass",
                                        PASSWORD,
                                        "-infile",
                                        csr.toString(),
                                        "-outfile",
                                        crt.toString(),
                                        "-rfc",
                                        "-validity",
                                        Integer.toString(validity)));
                extensions(sign);
                keytool(sign);
                chain.add(certificate(Files.readAllBytes(crt)));
                KeyStore caStore = load(Files.readAllBytes(ca));
                chain.add((X509Certificate) caStore.getCertificate("ca"));
                KeyStore leaf = load(Files.readAllBytes(store));
                PrivateKey key = (PrivateKey) leaf.getKey("leaf", PASSWORD.toCharArray());
                leaf.setKeyEntry(
                        "leaf", key, PASSWORD.toCharArray(), chain.toArray(new Certificate[0]));

                try (java.io.OutputStream out = Files.newOutputStream(store)) {
                    leaf.store(out, PASSWORD.toCharArray());
                }
            }

            byte[] p12 = Files.readAllBytes(store);
            KeyStore ks = load(p12);
            PrivateKey key = (PrivateKey) ks.getKey("leaf", PASSWORD.toCharArray());

            if (chain.isEmpty()) {
                chain.add((X509Certificate) ks.getCertificate("leaf"));
            }

            return new Made(chain, key, p12);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private void extensions(List<String> args) {
        if (san != null) {
            args.addAll(List.of("-ext", "san=" + san));
        }

        if (eku != null) {
            args.addAll(List.of("-ext", "eku=" + eku));
        }

        if (startdate != null) {
            args.addAll(List.of("-startdate", startdate));
        }
    }

    private static KeyStore load(byte[] p12) throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(new ByteArrayInputStream(p12), PASSWORD.toCharArray());
        return ks;
    }

    private static X509Certificate certificate(byte[] bytes) throws GeneralSecurityException {
        return (X509Certificate)
                CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(bytes));
    }

    private static void keytool(List<String> args) {
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "keytool").toString());
        command.addAll(args);

        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

            if (p.waitFor() != 0) {
                throw new IllegalStateException("keytool " + args.get(0) + " failed: " + out);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /**
     * PEM of certificates.
     *
     * @param chain the certificates
     * @return the text
     */
    public static String pem(List<X509Certificate> chain) {
        StringBuilder out = new StringBuilder();

        for (X509Certificate c : chain) {
            try {
                out.append(block("CERTIFICATE", c.getEncoded()));
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException(e);
            }
        }

        return out.toString();
    }

    /**
     * One PEM block.
     *
     * @param label the label
     * @param der the bytes
     * @return the block
     */
    public static String block(String label, byte[] der) {
        return "-----BEGIN "
                + label
                + "-----\n"
                + Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(der)
                + "\n-----END "
                + label
                + "-----\n";
    }

    /** A certificate made: chain (leaf first), key, and the PKCS#12 file ({@link #PASSWORD}). */
    public static final class Made {

        private final List<X509Certificate> chain;
        private final PrivateKey key;
        private final byte[] pkcs12;

        private Made(List<X509Certificate> chain, PrivateKey key, byte[] pkcs12) {
            this.chain = List.copyOf(chain);
            this.key = key;
            this.pkcs12 = pkcs12;
        }

        /**
         * @return the chain, leaf first
         */
        public List<X509Certificate> chain() {
            return chain;
        }

        /**
         * @return the key
         */
        public PrivateKey key() {
            return key;
        }

        /**
         * @return the PKCS#12 bytes
         */
        public byte[] pkcs12() {
            return pkcs12.clone();
        }

        /**
         * @return the chain as PEM
         */
        public String certificatePem() {
            return pem(chain);
        }

        /**
         * @return the key as unencrypted PKCS#8 PEM
         */
        public String keyPem() {
            return block("PRIVATE KEY", key.getEncoded());
        }
    }
}
