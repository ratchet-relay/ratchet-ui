package com.ratchetrelay.ui.model.unlock;

import com.ratchetrelay.ui.crypto.KdfParameters;
import java.time.Instant;
import java.util.Objects;

/**
 * A user's passphrase as stored: never the passphrase, only the KDF's salt (base64url) and
 * parameters, and the data key wrapped under the key they give (sealed, base64).
 */
public final class UnlockPassphrase {

    private final long userId;
    private final KdfParameters parameters;
    private final String salt;
    private final String wrappedKey;
    private final Instant createdAt;
    private final Instant updatedAt;

    /**
     * @param userId the user
     * @param parameters the Argon2id parameters
     * @param salt the salt, base64url
     * @param wrappedKey the sealed, wrapped data key, base64
     * @param createdAt when first set
     * @param updatedAt when last set
     */
    public UnlockPassphrase(
            long userId,
            KdfParameters parameters,
            String salt,
            String wrappedKey,
            Instant createdAt,
            Instant updatedAt) {
        this.userId = userId;
        this.parameters = Objects.requireNonNull(parameters, "parameters");
        this.salt = Objects.requireNonNull(salt, "salt");
        this.wrappedKey = Objects.requireNonNull(wrappedKey, "wrappedKey");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
    }

    /**
     * @return the user
     */
    public long userId() {
        return userId;
    }

    /**
     * @return the Argon2id parameters
     */
    public KdfParameters parameters() {
        return parameters;
    }

    /**
     * @return the salt, base64url
     */
    public String salt() {
        return salt;
    }

    /**
     * @return the sealed, wrapped data key, base64
     */
    public String wrappedKey() {
        return wrappedKey;
    }

    /**
     * @return when first set
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * @return when last set
     */
    public Instant updatedAt() {
        return updatedAt;
    }

    @Override
    public String toString() {
        return "UnlockPassphrase{user " + userId + " " + parameters + "}";
    }
}
