package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.exception.CryptoException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HexFormat;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;

/** The {@link Keyring} over one master key. Thread-safe. */
public final class MasterKeyring implements Keyring {

    static final byte VERSION = 1;
    private static final int NONCE = 12;
    private static final int TAG_BITS = 128;
    private static final int HEAD = 1 + MasterKey.ID_LENGTH + NONCE;
    private static final String CIPHER = "AES/GCM/NoPadding";

    private final SecureRandom random;
    private volatile MasterKey key;

    /**
     * @param random the source of nonces
     */
    public MasterKeyring(SecureRandom random) {
        this.random = random;
    }

    @Override
    public boolean isReady() {
        return key != null;
    }

    @Override
    public void use(MasterKey key) {
        this.key = key;
    }

    @Override
    public String keyId() {
        return current().id();
    }

    @Override
    public byte[] seal(byte[] plain, String context) {
        MasterKey k = current();
        byte[] nonce = new byte[NONCE];
        random.nextBytes(nonce);

        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, k.secretKey(), new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] body = cipher.doFinal(plain);
            byte[] out = new byte[HEAD + body.length];
            out[0] = VERSION;
            System.arraycopy(k.idBytes(), 0, out, 1, MasterKey.ID_LENGTH);
            System.arraycopy(nonce, 0, out, 1 + MasterKey.ID_LENGTH, NONCE);
            System.arraycopy(body, 0, out, HEAD, body.length);
            return out;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM failed to seal", e);
        }
    }

    @Override
    public byte[] open(byte[] sealed, String context) {
        MasterKey k = current();

        if (sealed.length < HEAD + TAG_BITS / 8) {
            throw new CryptoException("a sealed value of " + sealed.length + " bytes is too short");
        }

        if (sealed[0] != VERSION) {
            throw new CryptoException("unknown sealed value version " + (sealed[0] & 0xFF));
        }

        byte[] id = Arrays.copyOfRange(sealed, 1, 1 + MasterKey.ID_LENGTH);

        if (!MessageDigest.isEqual(id, k.idBytes())) {
            throw new CryptoException(
                    "sealed under master key "
                            + HexFormat.of().formatHex(id)
                            + ", but the key in use is "
                            + k.id());
        }

        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(
                    Cipher.DECRYPT_MODE,
                    k.secretKey(),
                    new GCMParameterSpec(TAG_BITS, sealed, 1 + MasterKey.ID_LENGTH, NONCE));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(sealed, HEAD, sealed.length - HEAD);
        } catch (AEADBadTagException e) {
            throw new CryptoException(
                    "the sealed value does not open: changed, or sealed for another place");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM failed to open", e);
        }
    }

    private MasterKey current() {
        MasterKey k = key;

        if (k == null) {
            throw new IllegalStateException("no master key is in use yet (setup step 4)");
        }

        return k;
    }
}
