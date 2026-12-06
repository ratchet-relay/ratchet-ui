package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.exception.CryptoException;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.util.Objects;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

/**
 * An {@link IssuerKey} kept in the database: the private key in memory here, sealed by {@link
 * IssuerKeySeal} when stored.
 */
public final class DatabaseIssuerKey implements IssuerKey {

    private static final String SIGNATURE = "SHA256withECDSA";

    private final PrivateKey privateKey;
    private final PublicKey publicKey;

    /**
     * @param privateKey the private key, EC P-256
     * @param publicKey its public key
     */
    public DatabaseIssuerKey(PrivateKey privateKey, PublicKey publicKey) {
        this.privateKey = Objects.requireNonNull(privateKey, "privateKey");
        this.publicKey = Objects.requireNonNull(publicKey, "publicKey");
    }

    /**
     * Makes a new key, EC P-256.
     *
     * @param random the source of randomness
     * @return the key
     */
    public static DatabaseIssuerKey generate(SecureRandom random) {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"), random);
            KeyPair pair = g.generateKeyPair();
            return new DatabaseIssuerKey(pair.getPrivate(), pair.getPublic());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("an EC P-256 key pair", e);
        }
    }

    /**
     * @return the private key, for {@link IssuerKeySeal} only
     */
    PrivateKey privateKey() {
        return privateKey;
    }

    @Override
    public PublicKey publicKey() {
        return publicKey;
    }

    @Override
    public ContentSigner signer() {
        try {
            return new JcaContentSignerBuilder(SIGNATURE).build(privateKey);
        } catch (OperatorCreationException e) {
            throw new CryptoException("cannot sign with the issuer key", e);
        }
    }

    @Override
    public String toString() {
        return "DatabaseIssuerKey{" + publicKeySha256() + "}";
    }
}
