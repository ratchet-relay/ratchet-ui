package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.event.SessionUnlockedEvent;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.Rights;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.service.AdminRecheckService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.UserCertificateService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;

/**
 * The {@link AdminRecheckService}, run on {@link SessionUnlockedEvent} before the unlock answers.
 * The checks go through {@link RightsService#me} with {@code refresh}, on virtual threads. Checks
 * still running at the deadline are not interrupted: they finish in the background and still record
 * what the cluster says. Certificates without a stored key, or expired, are skipped.
 */
public final class AdminRecheckServiceImpl implements AdminRecheckService, AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(AdminRecheckServiceImpl.class);

    private final UserCertificateService certificates;
    private final RightsService rights;
    private final Clock clock;
    private final Duration limit;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    /**
     * @param certificates the users' certificates
     * @param rights reads and records the rights
     * @param clock the clock (expiry)
     * @param limit how long the unlock waits in all
     */
    public AdminRecheckServiceImpl(
            UserCertificateService certificates,
            RightsService rights,
            Clock clock,
            Duration limit) {
        this.certificates = certificates;
        this.rights = rights;
        this.clock = clock;
        this.limit = limit;
    }

    /**
     * @param event a session just unlocked
     */
    @EventListener
    public void sessionUnlocked(SessionUnlockedEvent event) {
        recheck(event.userId(), event.sessionId());
    }

    @Override
    public int recheck(long userId, String sessionId) {
        long deadline = System.nanoTime() + limit.toNanos();
        Instant now = clock.instant();
        List<Future<Rights>> checks = new ArrayList<>();
        List<Long> clusters = new ArrayList<>();

        for (UserCertificate c : certificates.forUser(userId)) {
            if (c.privateKey().isEmpty() || !c.info().notAfter().isAfter(now)) {
                continue;
            }

            long clusterId = c.clusterId();
            clusters.add(clusterId);
            checks.add(executor.submit(() -> rights.me(userId, sessionId, clusterId, true)));
        }

        int answered = 0;

        for (int i = 0; i < checks.size(); i++) {
            try {
                checks.get(i).get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                answered++;
            } catch (TimeoutException e) {
                LOG.info(
                        "Admin recheck of user {} on cluster {}: no answer within {} s",
                        userId,
                        clusters.get(i),
                        limit.toSeconds());
            } catch (ExecutionException e) {
                LOG.info(
                        "Admin recheck of user {} on cluster {} failed ({}); the proof stays",
                        userId,
                        clusters.get(i),
                        why(e.getCause()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        return answered;
    }

    /** Stops the checks still running (at shutdown). */
    @Override
    public void close() {
        executor.shutdownNow();
    }

    // The reason or the class only: an exception's text is not logged here.
    private static String why(Throwable t) {
        return t instanceof RefusedException r ? r.reason().id() : t.getClass().getSimpleName();
    }
}
