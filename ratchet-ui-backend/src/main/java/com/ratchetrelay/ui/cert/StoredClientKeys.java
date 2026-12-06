package com.ratchetrelay.ui.cert;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.connect.ClientKey;
import com.ratchetrelay.ui.connect.ClientKeys;
import com.ratchetrelay.ui.crypto.KeyWrap;
import com.ratchetrelay.ui.store.UserCertRepository;
import com.ratchetrelay.ui.user.UnlockMethods;
import com.ratchetrelay.ui.user.UnlockedKeys;

/** The {@link ClientKeys} from the stored certificates, opened with the session's data key. */
public final class StoredClientKeys implements ClientKeys {

    private final UserCertRepository certificates;
    private final UnlockMethods unlockMethods;
    private final UnlockedKeys unlocked;
    private final PrivateKeySeal seal;

    /**
     * @param certificates the stored certificates
     * @param unlockMethods the unlock (to tell locked from no method)
     * @param unlocked the sessions' data keys
     * @param seal how keys are stored
     */
    public StoredClientKeys(
            UserCertRepository certificates,
            UnlockMethods unlockMethods,
            UnlockedKeys unlocked,
            PrivateKeySeal seal) {
        this.certificates = certificates;
        this.unlockMethods = unlockMethods;
        this.unlocked = unlocked;
        this.seal = seal;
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

    private UserCertificate stored(long userId, long clusterId) {
        return certificates
                .find(userId, clusterId)
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.NO_CERTIFICATE,
                                "you have no certificate for cluster " + clusterId));
    }
}
