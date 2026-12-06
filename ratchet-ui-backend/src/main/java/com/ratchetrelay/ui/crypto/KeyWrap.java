package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.exception.CryptoException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.KDF;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.HKDFParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The B unlock's key wrapping: a user's data key (32 random bytes) wrapped by an unlock key (from a
 * passkey's PRF output or a passphrase), and the user's private keys encrypted under the data key.
 * AES-256-GCM; a wrapped value is the 12-byte nonce followed by the ciphertext and its 16-byte tag.
 * The associated data names where the value belongs (user, passkey, cluster), so a value moved
 * elsewhere does not open.
 */
public final class KeyWrap {

    /** The length of data keys and unlock keys. */
    public static final int KEY_BYTES = 32;

    /** The length of a PRF output (WebAuthn PRF: HMAC-SHA-256). */
    public static final int PRF_BYTES = 32;

    private static final int NONCE = 12;
    private static final int TAG_BITS = 128;
    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final byte[] PASSKEY_INFO =
            "ratchet-ui unlock passkey v1".getBytes(StandardCharsets.US_ASCII);

    private KeyWrap() {}

    /**
     * Makes a data key.
     *
     * @param random the source of randomness
     * @return 32 random bytes; the caller zeroes them when done
     */
    public static byte[] newDataKey(SecureRandom random) {
        byte[] key = new byte[KEY_BYTES];
        random.nextBytes(key);
        return key;
    }

    /**
     * The unlock key of a passkey: HKDF-SHA256 of its PRF output (no salt; the PRF's own salt is
     * the install's).
     *
     * @param prfOutput the PRF output, 32 bytes
     * @return the unlock key; the caller zeroes it when done
     * @throws CryptoException when the output is not 32 bytes
     */
    public static byte[] passkeyUnlockKey(byte[] prfOutput) {
        if (prfOutput == null || prfOutput.length != PRF_BYTES) {
            throw new CryptoException("a PRF output has " + PRF_BYTES + " bytes");
        }

        return hkdf(prfOutput, PASSKEY_INFO, KEY_BYTES);
    }

    /**
     * HKDF-SHA256 (RFC 5869) with an empty salt.
     *
     * @param ikm the input key material
     * @param info the context
     * @param length the output length
     * @return the output key material
     */
    static byte[] hkdf(byte[] ikm, byte[] info, int length) {
        return hkdf(new byte[0], ikm, info, length);
    }

    /**
     * HKDF-SHA256 (RFC 5869).
     *
     * @param salt the salt, empty for none
     * @param ikm the input key material
     * @param info the context
     * @param length the output length
     * @return the output key material
     */
    static byte[] hkdf(byte[] salt, byte[] ikm, byte[] info, int length) {
        try {
            KDF kdf = KDF.getInstance("HKDF-SHA256");
            HKDFParameterSpec.Builder extract = HKDFParameterSpec.ofExtract().addIKM(ikm);

            if (salt.length > 0) {
                extract.addSalt(salt);
            }

            return kdf.deriveData(extract.thenExpand(info, length));
        } catch (GeneralSecurityException e) {
            throw new CryptoException("HKDF failed: " + e.getClass().getName(), e);
        }
    }

    /**
     * Encrypts a value under a key.
     *
     * @param key a 32-byte key
     * @param plain the value
     * @param associated where the value belongs
     * @param random the source of the nonce
     * @return nonce, ciphertext and tag
     */
    public static byte[] wrap(byte[] key, byte[] plain, String associated, SecureRandom random) {
        byte[] nonce = new byte[NONCE];
        random.nextBytes(nonce);

        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, aes(key), new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(associated.getBytes(StandardCharsets.UTF_8));
            byte[] sealed = cipher.doFinal(plain);
            byte[] out = Arrays.copyOf(nonce, NONCE + sealed.length);
            System.arraycopy(sealed, 0, out, NONCE, sealed.length);
            return out;
        } catch (GeneralSecurityException e) {
            throw new CryptoException("wrapping failed: " + e.getClass().getName(), e);
        }
    }

    /**
     * Decrypts a value.
     *
     * @param key the 32-byte key it was wrapped under
     * @param wrapped nonce, ciphertext and tag
     * @param associated where the value belongs, as when wrapped
     * @return the value; the caller zeroes it when it is a key
     * @throws CryptoException when it does not open: another key (a wrong PRF output or
     *     passphrase), another place, or changed bytes
     */
    public static byte[] unwrap(byte[] key, byte[] wrapped, String associated) {
        if (wrapped == null || wrapped.length < NONCE + TAG_BITS / 8) {
            throw new CryptoException("a wrapped value is too short");
        }

        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(
                    Cipher.DECRYPT_MODE,
                    aes(key),
                    new GCMParameterSpec(TAG_BITS, wrapped, 0, NONCE));
            cipher.updateAAD(associated.getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(wrapped, NONCE, wrapped.length - NONCE);
        } catch (AEADBadTagException e) {
            throw new CryptoException("the wrapped value does not open with this key");
        } catch (GeneralSecurityException e) {
            throw new CryptoException("unwrapping failed: " + e.getClass().getName(), e);
        }
    }

    /**
     * Zeroes a secret.
     *
     * @param secret the bytes, or null
     */
    public static void wipe(byte[] secret) {
        if (secret != null) {
            Arrays.fill(secret, (byte) 0);
        }
    }

    private static SecretKey aes(byte[] key) {
        if (key == null || key.length != KEY_BYTES) {
            throw new CryptoException("a wrapping key has " + KEY_BYTES + " bytes");
        }

        return new SecretKeySpec(key, "AES");
    }
}
