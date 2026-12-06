package com.ratchetrelay.ui.dto.unlock;

import com.ratchetrelay.ui.model.unlock.Passkey;
import java.time.Instant;
import java.util.List;

/** A passkey as listed; {@code unlocks}: it wraps the data key (else it only signs in). */
public record PasskeyResponse(
        long id,
        String label,
        Instant createdAt,
        Instant lastUsedAt,
        boolean backupEligible,
        boolean backedUp,
        List<String> transports,
        boolean unlocks) {

    public static PasskeyResponse of(Passkey p) {
        return new PasskeyResponse(
                p.id(),
                p.label(),
                p.createdAt(),
                p.lastUsedAt().orElse(null),
                p.backupEligible(),
                p.backupState(),
                List.copyOf(p.transports()),
                p.unlocks());
    }
}
