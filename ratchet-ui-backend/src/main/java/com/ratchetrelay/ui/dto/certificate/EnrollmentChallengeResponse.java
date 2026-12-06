package com.ratchetrelay.ui.dto.certificate;

import com.ratchetrelay.ui.crypto.ChallengeSignatures;
import com.ratchetrelay.ui.model.certificate.EnrollmentChallenge;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

/**
 * A challenge for the browser to sign with the user's own key ({@code POST
 * /api/clusters/{id}/certificate/challenge}).
 *
 * @param challengeId the id to send back with the signature
 * @param challenge the bytes to sign, base64url
 * @param expiresAt when it can no longer be used
 * @param algorithms the signatures taken, as JOSE names them
 */
public record EnrollmentChallengeResponse(
        String challengeId, String challenge, Instant expiresAt, List<String> algorithms) {

    /**
     * @param c the challenge
     * @return its view
     */
    public static EnrollmentChallengeResponse of(EnrollmentChallenge c) {
        return new EnrollmentChallengeResponse(
                c.id(),
                Base64.getUrlEncoder().withoutPadding().encodeToString(c.bytes()),
                c.expiresAt(),
                ChallengeSignatures.ALGORITHMS);
    }
}
