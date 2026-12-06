package com.ratchetrelay.ui.model.certificate;

import java.util.Arrays;
import java.util.Optional;

/**
 * A certificate as the browser sends it: with its private key, as PEM (chain, leaf first, and an
 * unencrypted PKCS#8 key) or PKCS#12 (with its password), for a cluster in mode {@code uploaded};
 * or, for a cluster in mode {@code issued}, an enrollment: the chain and a signature over a
 * challenge, with no key. Holds secrets: {@link #wipe()} when done; never logged.
 */
public final class CertificateUpload {

    /** The forms. */
    public enum Format {
        /** PEM chain and PKCS#8 key. */
        PEM,
        /** A PKCS#12 file and its password. */
        PKCS12,
        /** An enrollment: PEM chain, a challenge's id and the signature over it; no key. */
        ENROLLMENT
    }

    private final Format format;
    private final String certificate;
    private final String privateKey;
    private final byte[] pkcs12;
    private final char[] password;
    private final String challengeId;
    private final String signature;

    private CertificateUpload(
            Format format,
            String certificate,
            String privateKey,
            byte[] pkcs12,
            char[] password,
            String challengeId,
            String signature) {
        this.format = format;
        this.certificate = certificate;
        this.privateKey = privateKey;
        this.pkcs12 = pkcs12;
        this.password = password;
        this.challengeId = challengeId;
        this.signature = signature;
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
                null,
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
                Format.PKCS12,
                null,
                null,
                pkcs12,
                password == null ? new char[0] : password,
                null,
                null);
    }

    /**
     * An enrollment (mode {@code issued}): no key.
     *
     * @param challengeId the challenge's id
     * @param certificate the chain, leaf first
     * @param signature the signature over the challenge's bytes, base64url
     * @return the upload
     */
    public static CertificateUpload enrollment(
            String challengeId, String certificate, String signature) {
        return new CertificateUpload(
                Format.ENROLLMENT,
                certificate == null ? "" : certificate,
                null,
                null,
                null,
                challengeId == null ? "" : challengeId,
                signature == null ? "" : signature);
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
     * @return the challenge's id (enrollment only)
     */
    public Optional<String> challengeId() {
        return Optional.ofNullable(challengeId);
    }

    /**
     * @return the signature over the challenge, base64url (enrollment only)
     */
    public Optional<String> signature() {
        return Optional.ofNullable(signature);
    }

    /**
     * @return the size in characters or bytes, for the 64 KiB limit
     */
    public int size() {
        return switch (format) {
            case PEM -> certificate.length() + privateKey.length();
            case PKCS12 -> pkcs12.length + password.length;
            case ENROLLMENT -> certificate.length() + challengeId.length() + signature.length();
        };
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
