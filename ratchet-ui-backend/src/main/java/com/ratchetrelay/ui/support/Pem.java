package com.ratchetrelay.ui.support;

import com.ratchetrelay.ui.exception.RefusedException;
import java.io.ByteArrayInputStream;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PEM text: its blocks, and the certificates among them. Messages never quote a block's content.
 */
public final class Pem {

    private static final Pattern BLOCK =
            Pattern.compile(
                    "-----BEGIN ([A-Z0-9 ]+)-----\\s*([A-Za-z0-9+/=\\s]*?)-----END \\1-----");
    private static final String CERTIFICATE = "CERTIFICATE";

    private Pem() {}

    /** One PEM block: its label and its DER bytes. */
    public static final class Block {

        private final String label;
        private final byte[] der;

        private Block(String label, byte[] der) {
            this.label = label;
            this.der = der;
        }

        /**
         * @return the label, such as {@code CERTIFICATE} or {@code PRIVATE KEY}
         */
        public String label() {
            return label;
        }

        /**
         * @return the DER bytes (the caller may wipe them)
         */
        public byte[] der() {
            return der;
        }

        @Override
        public String toString() {
            return "Pem.Block{" + label + "}";
        }
    }

    /**
     * The blocks of a PEM text, in order.
     *
     * @param text the text
     * @param what what it is, for messages
     * @return the blocks
     * @throws RefusedException CERTIFICATE_INVALID when a block's base64 is broken
     */
    public static List<Block> blocks(String text, String what) {
        List<Block> out = new ArrayList<>();
        Matcher m = BLOCK.matcher(text == null ? "" : text);

        while (m.find()) {
            try {
                out.add(new Block(m.group(1), Base64.getMimeDecoder().decode(m.group(2))));
            } catch (IllegalArgumentException e) {
                throw new RefusedException(
                        RefusedException.Reason.CERTIFICATE_INVALID,
                        what + ": a " + m.group(1) + " block is not valid base64");
            }
        }

        return out;
    }

    /**
     * The certificates of a PEM text, in order; other blocks are refused.
     *
     * @param text the text
     * @param what what it is, for messages
     * @return one or more certificates
     * @throws RefusedException CERTIFICATE_INVALID when there is none, or one does not parse
     */
    public static List<X509Certificate> certificates(String text, String what) {
        List<X509Certificate> out = new ArrayList<>();

        for (Block b : blocks(text, what)) {
            if (!b.label().equals(CERTIFICATE)) {
                throw new RefusedException(
                        RefusedException.Reason.CERTIFICATE_INVALID,
                        what + ": only CERTIFICATE blocks are expected, not " + b.label());
            }

            out.add(certificate(b.der(), what));
        }

        if (out.isEmpty()) {
            throw new RefusedException(
                    RefusedException.Reason.CERTIFICATE_INVALID,
                    what + ": no PEM certificate (-----BEGIN CERTIFICATE-----) found");
        }

        return out;
    }

    /**
     * A certificate from DER.
     *
     * @param der the bytes
     * @param what what it is, for messages
     * @return the certificate
     * @throws RefusedException CERTIFICATE_INVALID when it does not parse
     */
    public static X509Certificate certificate(byte[] der, String what) {
        try {
            return (X509Certificate)
                    CertificateFactory.getInstance("X.509")
                            .generateCertificate(new ByteArrayInputStream(der));
        } catch (CertificateException | ClassCastException e) {
            throw new RefusedException(
                    RefusedException.Reason.CERTIFICATE_INVALID,
                    what + ": a certificate does not parse as X.509");
        }
    }

    /**
     * One PEM block.
     *
     * @param label the label, such as {@code CERTIFICATE REQUEST}
     * @param der the bytes
     * @return the block, lines of 64 characters, ending with a line break
     */
    public static String encode(String label, byte[] der) {
        return "-----BEGIN "
                + label
                + "-----\n"
                + Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(der)
                + "\n-----END "
                + label
                + "-----\n";
    }

    /**
     * PEM text of certificates.
     *
     * @param chain the certificates
     * @return the text, one block each
     */
    public static String encode(List<X509Certificate> chain) {
        StringBuilder out = new StringBuilder();
        Base64.Encoder base64 = Base64.getMimeEncoder(64, new byte[] {'\n'});

        for (X509Certificate c : chain) {
            try {
                out.append("-----BEGIN CERTIFICATE-----\n")
                        .append(base64.encodeToString(c.getEncoded()))
                        .append("\n-----END CERTIFICATE-----\n");
            } catch (java.security.cert.CertificateEncodingException e) {
                throw new IllegalStateException("a parsed certificate does not encode", e);
            }
        }

        return out.toString();
    }
}
