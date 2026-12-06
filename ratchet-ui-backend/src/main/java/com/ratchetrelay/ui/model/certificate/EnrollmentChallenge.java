package com.ratchetrelay.ui.model.certificate;

import java.time.Instant;
import java.util.Objects;

/**
 * A challenge an enrolling user's browser signs with the user's own key (u5.md section 3.1): the
 * UTF-8 text of {@code ratchet-ui enrollment v1}, bound to one session, user and cluster. Kept in
 * memory only, used once.
 */
public final class EnrollmentChallenge {

    private final String id;
    private final String sessionId;
    private final long userId;
    private final long clusterId;
    private final byte[] bytes;
    private final Instant expiresAt;

    /**
     * @param id the challenge's id, as the browser sends it back
     * @param sessionId the session it was given to
     * @param userId the user it was given to
     * @param clusterId the cluster it is for
     * @param bytes the bytes to sign; copied
     * @param expiresAt when it can no longer be used
     */
    public EnrollmentChallenge(
            String id,
            String sessionId,
            long userId,
            long clusterId,
            byte[] bytes,
            Instant expiresAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
        this.userId = userId;
        this.clusterId = clusterId;
        this.bytes = Objects.requireNonNull(bytes, "bytes").clone();
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    }

    /**
     * @return the challenge's id
     */
    public String id() {
        return id;
    }

    /**
     * @return the session it was given to
     */
    public String sessionId() {
        return sessionId;
    }

    /**
     * @return the user it was given to
     */
    public long userId() {
        return userId;
    }

    /**
     * @return the cluster it is for
     */
    public long clusterId() {
        return clusterId;
    }

    /**
     * @return the bytes to sign, a copy
     */
    public byte[] bytes() {
        return bytes.clone();
    }

    /**
     * @return when it can no longer be used
     */
    public Instant expiresAt() {
        return expiresAt;
    }

    /**
     * @param now now
     * @return whether it can no longer be used
     */
    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    @Override
    public String toString() {
        return "EnrollmentChallenge{user=" + userId + ", cluster=" + clusterId + "}";
    }
}
