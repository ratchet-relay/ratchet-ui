package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.exception.CryptoException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * The 256-bit key everything secret in the database is sealed under. Its id (the first 8 bytes of
 * its SHA-256, in hex) is stored next to each sealed value, so a rotation knows which key opens
 * what.
 */
public final class MasterKey {

    /** The key length in bytes. */
    public static final int LENGTH = 32;

    /** The id length in bytes. */
    public static final int ID_LENGTH = 8;

    private final byte[] key;
    private final byte[] id;

    private MasterKey(byte[] key) {
        this.key = key;
        this.id = Arrays.copyOf(sha256(key), ID_LENGTH);
    }

    /**
     * A key from its bytes (copied).
     *
     * @param key 32 bytes
     * @return the key
     * @throws CryptoException when the length is not 32
     */
    public static MasterKey of(byte[] key) {
        if (key.length != LENGTH) {
            throw new CryptoException("a master key is " + LENGTH + " bytes, not " + key.length);
        }

        return new MasterKey(key.clone());
    }

    /**
     * A key from base64 text.
     *
     * @param text base64 of 32 bytes; surrounding white space is ignored
     * @return the key
     * @throws CryptoException when the text is not base64 of 32 bytes (the message never holds the
     *     text)
     */
    public static MasterKey fromBase64(String text) {
        byte[] bytes;

        try {
            bytes = Base64.getDecoder().decode(text.strip());
        } catch (IllegalArgumentException e) {
            throw new CryptoException("the master key is not valid base64");
        }

        return of(bytes);
    }

    /**
     * A new random key.
     *
     * @param random the source of randomness
     * @return the key
     */
    public static MasterKey generate(SecureRandom random) {
        byte[] bytes = new byte[LENGTH];
        random.nextBytes(bytes);
        return new MasterKey(bytes);
    }

    /**
     * The key as base64, for the key file.
     *
     * @return the text
     */
    public String toBase64() {
        return Base64.getEncoder().encodeToString(key);
    }

    /**
     * The id: 16 hex characters.
     *
     * @return the id
     */
    public String id() {
        return HexFormat.of().formatHex(id);
    }

    byte[] idBytes() {
        return id.clone();
    }

    SecretKey secretKey() {
        return new SecretKeySpec(key, "AES");
    }

    /** Shows the id only. */
    @Override
    public String toString() {
        return "MasterKey{id=" + id() + "}";
    }

    private static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing from the JDK", e);
        }
    }
}
