package com.ratchetrelay.ui.model.user;

import java.time.Instant;
import java.util.Objects;

/** A link sent by mail, as stored: never the token, only what it is for (its hash finds it). */
public final class EmailToken {

    private final long id;
    private final long userId;
    private final EmailTokenPurpose purpose;
    private final String email;
    private final Instant expiresAt;

    /**
     * @param id the stored id
     * @param userId the user
     * @param purpose what it is for
     * @param email the address it went to (and, to confirm, the one to set)
     * @param expiresAt when it stops working
     */
    public EmailToken(
            long id, long userId, EmailTokenPurpose purpose, String email, Instant expiresAt) {
        this.id = id;
        this.userId = userId;
        this.purpose = Objects.requireNonNull(purpose, "purpose");
        this.email = Objects.requireNonNull(email, "email");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    }

    /**
     * @return the stored id
     */
    public long id() {
        return id;
    }

    /**
     * @return the user
     */
    public long userId() {
        return userId;
    }

    /**
     * @return what it is for
     */
    public EmailTokenPurpose purpose() {
        return purpose;
    }

    /**
     * @return the address it went to
     */
    public String email() {
        return email;
    }

    /**
     * @return when it stops working
     */
    public Instant expiresAt() {
        return expiresAt;
    }

    @Override
    public String toString() {
        return "EmailToken{" + id + " " + purpose.id() + " user " + userId + "}";
    }
}
