package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.UnlockedKeys;
import com.ratchetrelay.ui.crypto.KeyWrap;
import com.ratchetrelay.ui.crypto.PrivateKeySeal;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.ClientKey;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.ClientKeyService;
import com.ratchetrelay.ui.service.UnlockMethodService;
import com.ratchetrelay.ui.support.Pem;
import java.time.Clock;
import java.util.Map;

/**
 * The {@link ClientKeyService} from the stored certificates, opened with the session's data key.
 */
public final class ClientKeyServiceImpl implements ClientKeyService {

    private final UserCertRepository certificates;
    private final UnlockMethodService unlockMethods;
    private final UnlockedKeys unlocked;
    private final PrivateKeySeal seal;
    private final Clock clock;

    /**
     * @param certificates the stored certificates
     * @param unlockMethods the unlock (to tell locked from no method)
     * @param unlocked the sessions' data keys
     * @param seal how keys are stored
     * @param clock the clock (an expired certificate is refused before connecting)
     */
    public ClientKeyServiceImpl(
            UserCertRepository certificates,
            UnlockMethodService unlockMethods,
            UnlockedKeys unlocked,
            PrivateKeySeal seal,
            Clock clock) {
        this.certificates = certificates;
        this.unlockMethods = unlockMethods;
        this.unlocked = unlocked;
        this.seal = seal;
        this.clock = clock;
    }

    @Override
    public void check(long userId, String sessionId, long clusterId) {
        stored(userId, clusterId);
        unlockMethods.requireUnlocked(userId, sessionId);
    }

    @Override
    public ClientKey key(long userId, String sessionId, long clusterId) {
        UserCertificate c = stored(userId, clusterId);
        unlockMethods.requireUnlocked(userId, sessionId);
        String sealed =
                c.privateKey()
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NO_CERTIFICATE,
                                        "no private key is stored for your certificate on cluster "
                                                + clusterId));
        byte[] dataKey =
                unlocked.dataKey(sessionId, userId)
                        .orElseThrow(() -> {
                            unlockMethods.requireUnlocked(userId, sessionId);
                            return new IllegalStateException("locked while opening a key");
                        });

        try {
            return new ClientKey(
                    seal.open(userId, clusterId, sealed, dataKey),
                    Pem.certificates(c.certificate(), "stored certificate"));
        } finally {
            KeyWrap.wipe(dataKey);
        }
    }

    /**
     * The stored certificate, refused with 409 {@code certificate-expired} once its not-after has
     * passed: the handshake would fail as {@code tls-refused}, which tells the user nothing.
     */
    private UserCertificate stored(long userId, long clusterId) {
        UserCertificate c =
                certificates
                        .find(userId, clusterId)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NO_CERTIFICATE,
                                        "you have no certificate for cluster " + clusterId));

        if (!c.info().notAfter().isAfter(clock.instant())) {
            throw new RefusedException(
                    RefusedException.Reason.CERTIFICATE_EXPIRED,
                    "your certificate for cluster "
                            + clusterId
                            + " expired at "
                            + c.info().notAfter()
                            + ": upload a new one (PUT /api/clusters/"
                            + clusterId
                            + "/certificate)",
                    Map.of("notAfter", c.info().notAfter().toString()));
        }

        return c;
    }
}
