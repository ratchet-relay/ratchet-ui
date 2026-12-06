package com.ratchetrelay.ui.model.certificate;

import java.util.Arrays;
import java.util.Optional;

/**
 * A certificate with its private key, as the browser sends it: PEM (chain, leaf first, and an
 * unencrypted PKCS#8 key) or PKCS#12 (with its password). Holds secrets: {@link #wipe()} when done;
 * never logged.
 */
public final class CertificateUpload {

    /** The two forms. */
    public enum Format {
        /** PEM chain and PKCS#8 key. */
        PEM,
        /** A PKCS#12 file and its password. */
        PKCS12
    }

    private final Format format;
    private final String certificate;
    private final String privateKey;
    private final byte[] pkcs12;
    private final char[] password;

    private CertificateUpload(
            Format format, String certificate, String privateKey, byte[] pkcs12, char[] password) {
        this.format = format;
        this.certificate = certificate;
        this.privateKey = privateKey;
        this.pkcs12 = pkcs12;
        this.password = password;
    }

    /**
     * A PEM upload. The key is a {@code String}, which cannot be wiped: best effort only.
     *
     * @param certificate the chain, leaf first
     * @param privateKey the key, {@code BEGIN PRIVATE KEY}
     * @return the upload
     */
    public static CertificateUpload pem(String certificate, String privateKey) {
        return new CertificateUpload(
                Format.PEM,
                certificate == null ? "" : certificate,
                privateKey == null ? "" : privateKey,
                null,
                null);
    }

    /**
     * A PKCS#12 upload.
     *
     * @param pkcs12 the file's bytes; wiped by {@link #wipe()}
     * @param password its password; wiped by {@link #wipe()}
     * @return the upload
     */
    public static CertificateUpload pkcs12(byte[] pkcs12, char[] password) {
        return new CertificateUpload(
                Format.PKCS12, null, null, pkcs12, password == null ? new char[0] : password);
    }

    /**
     * @return the form
     */
    public Format format() {
        return format;
    }

    /**
     * @return the PEM chain (PEM only)
     */
    public Optional<String> certificate() {
        return Optional.ofNullable(certificate);
    }

    /**
     * @return the PEM key (PEM only)
     */
    public Optional<String> privateKey() {
        return Optional.ofNullable(privateKey);
    }

    /**
     * @return the PKCS#12 bytes (PKCS#12 only); not copied
     */
    public Optional<byte[]> pkcs12Bytes() {
        return Optional.ofNullable(pkcs12);
    }

    /**
     * @return the PKCS#12 password (PKCS#12 only); not copied
     */
    public Optional<char[]> password() {
        return Optional.ofNullable(password);
    }

    /**
     * @return the size in characters or bytes, for the 64 KiB limit
     */
    public int size() {
        return format == Format.PEM
                ? certificate.length() + privateKey.length()
                : pkcs12.length + password.length;
    }

    /** Zeroes what can be zeroed: the PKCS#12 bytes and password. */
    public void wipe() {
        if (pkcs12 != null) {
            Arrays.fill(pkcs12, (byte) 0);
        }

        if (password != null) {
            Arrays.fill(password, '\0');
        }
    }

    @Override
    public String toString() {
        return "CertificateUpload{" + format + "}";
    }
}
