package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.model.certificate.EnrollmentChallenge;
import java.util.Optional;

/**
 * The open enrollment challenges of signed-in sessions (u5.md section 3.1), in memory only, never
 * in a session attribute: each lives 5 minutes and is used once; a session holds at most 3, and a
 * fourth drops the oldest. They go with the session ({@link SessionCertificatesListener}).
 */
public interface EnrollmentChallenges {

    /**
     * Makes a challenge. Its text, signed as given:
     *
     * <pre>
     * ratchet-ui enrollment v1
     * origin: https://ui.example.org
     * user: 12
     * cluster: 3
     * challenge: &lt;id&gt;
     * nonce: &lt;32 random bytes, base64url&gt;
     * issued: 2026-12-06T10:00:00Z
     * </pre>
     *
     * @param sessionId the session
     * @param userId its user
     * @param clusterId the cluster
     * @param origin the UI's public URL
     * @return the challenge
     */
    EnrollmentChallenge issue(String sessionId, long userId, long clusterId, String origin);

    /**
     * Takes a session's challenge by id: it is gone afterwards, whatever the caller does with it.
     *
     * @param sessionId the session
     * @param challengeId the challenge's id
     * @return the challenge, if the session holds it and it has not expired
     */
    Optional<EnrollmentChallenge> take(String sessionId, String challengeId);

    /**
     * Drops a session's challenges.
     *
     * @param sessionId the session
     */
    void drop(String sessionId);

    /**
     * Drops a user's challenges in every session but one.
     *
     * @param userId the user
     * @param keep a session to keep, or null
     */
    void dropUser(long userId, String keep);

    /**
     * @return how many challenges are held, expired ones included (for tests and metrics)
     */
    int size();
}
