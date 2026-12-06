package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.event.AdminProofChangedEvent;
import com.ratchetrelay.ui.event.CertificateChangedEvent;
import com.ratchetrelay.ui.event.ClusterChangedEvent;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.UiAdminService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.context.event.EventListener;

/**
 * The real {@link UiAdminService} (u3.md section 6): a user holding a certificate, not expired, on
 * a cluster that exists, whose stored proof says admin on {@code *} and was read within the setting
 * {@code admin.proof-hours} (24). One query, its answer cached per user for 30 s; the entry goes
 * when the user's certificate changes, when a proof of theirs flips, when the proof time changes,
 * and for every user when a cluster changes.
 */
public final class UiAdminServiceImpl implements UiAdminService {

    /** How long an answer is cached. */
    public static final Duration CACHE = Duration.ofSeconds(30);

    private final Database database;
    private final UserCertRepository certificates;
    private final AccessSettingService settings;
    private final Clock clock;
    private final Map<Long, Cached> cache = new ConcurrentHashMap<>();
    // Raised at every drop: an answer read before a drop is not cached after it.
    private final AtomicLong generation = new AtomicLong();

    /**
     * @param database the database (nobody is an admin before it is open)
     * @param certificates the stored certificates and proofs
     * @param settings the settings (the proof time)
     * @param clock the clock
     */
    public UiAdminServiceImpl(
            Database database,
            UserCertRepository certificates,
            AccessSettingService settings,
            Clock clock) {
        this.database = database;
        this.certificates = certificates;
        this.settings = settings;
        this.clock = clock;
    }

    @Override
    public boolean isAdmin(long userId) {
        if (!database.isOpen()) {
            return false;
        }

        Instant now = clock.instant();
        Duration proof = settings.current().adminProof();
        Cached hit = cache.get(userId);

        if (hit != null && hit.proof.equals(proof) && hit.at.plus(CACHE).isAfter(now)) {
            return hit.admin;
        }

        long before = generation.get();
        boolean admin = certificates.hasAdminProof(userId, now.minus(proof), now);

        if (generation.get() == before) {
            cache.put(userId, new Cached(admin, now, proof));
        }

        return admin;
    }

    /**
     * @param event a certificate added, replaced or deleted
     */
    @EventListener
    public void certificateChanged(CertificateChangedEvent event) {
        generation.incrementAndGet();
        cache.remove(event.userId());
    }

    /**
     * @param event a proof that flipped
     */
    @EventListener
    public void adminProofChanged(AdminProofChangedEvent event) {
        generation.incrementAndGet();
        cache.remove(event.userId());
    }

    /**
     * @param event a cluster changed or removed (with every user's certificate for it)
     */
    @EventListener
    public void clusterChanged(ClusterChangedEvent event) {
        generation.incrementAndGet();
        cache.clear();
    }

    /**
     * @return how many users are cached (for tests)
     */
    public int size() {
        return cache.size();
    }

    private static final class Cached {

        private final boolean admin;
        private final Instant at;
        private final Duration proof;

        private Cached(boolean admin, Instant at, Duration proof) {
            this.admin = admin;
            this.at = at;
            this.proof = proof;
        }
    }
}
