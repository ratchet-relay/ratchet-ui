package com.ratchetrelay.ui.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.event.SessionUnlockedEvent;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.Rights;
import com.ratchetrelay.ui.model.certificate.CertificateInfo;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.model.issuer.IssuerKeyStore;
import com.ratchetrelay.ui.model.issuer.IssuerState;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.UserCertificateService;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * {@link AdminRecheckServiceImpl}: every cluster with a key, and every enrollment under an active
 * issuer in date, in parallel, within the limit; failures and late answers do not fail the unlock.
 */
public class AdminRecheckServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-05T00:00:00Z");

    private final Set<Long> asked = ConcurrentHashMap.newKeySet();
    private final CountDownLatch release = new CountDownLatch(1);

    @Test
    void checksEachClusterWithAKeyInParallelWithinTheLimit() throws Exception {
        List<UserCertificate> certificates =
                List.of(
                        certificate(1, true, NOW.plusSeconds(3600)),
                        certificate(2, true, NOW.plusSeconds(3600)),
                        certificate(3, true, NOW.plusSeconds(3600)),
                        certificate(4, false, NOW.plusSeconds(3600)),
                        certificate(5, true, NOW),
                        certificate(6, false, NOW.plusSeconds(3600)),
                        certificate(7, false, NOW.plusSeconds(3600)));
        CountDownLatch bothStarted = new CountDownLatch(2);

        try (AdminRecheckServiceImpl recheck =
                new AdminRecheckServiceImpl(
                        certificates(certificates),
                        rights(bothStarted),
                        issuers(),
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        Duration.ofMillis(500))) {
            long start = System.nanoTime();
            assertEquals(2, recheck.recheck(9, "session"), "clusters 1 and 4 answered");
            long took = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            assertTrue(took < 2000, "waited " + took + " ms");
            assertEquals(
                    Set.of(1L, 2L, 3L, 4L),
                    asked,
                    "expired, or an enrollment under an ended or no issuer: skipped");
            assertTrue(bothStarted.await(0, TimeUnit.SECONDS), "1 and 3 ran at the same time");

            asked.clear();
            recheck.sessionUnlocked(new SessionUnlockedEvent(9, "session"));
            assertEquals(Set.of(1L, 2L, 3L, 4L), asked, "the event runs it");
            release.countDown();
        }
    }

    /** Cluster 4's issuer is in date, 6's has ended, 7 has none. */
    private IssuerRepository issuers() {
        return (IssuerRepository)
                Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[] {IssuerRepository.class},
                        (proxy, method, args) -> {
                            if (!method.getName().equals("find") || args[1] != IssuerState.ACTIVE) {
                                throw new UnsupportedOperationException(method.getName());
                            }

                            long cluster = (Long) args[0];

                            if (cluster == 7) {
                                return Optional.empty();
                            }

                            Instant end = cluster == 4 ? NOW.plusSeconds(3600) : NOW;
                            return Optional.of(
                                    Issuer.builder()
                                            .id(cluster)
                                            .clusterId(cluster)
                                            .state(IssuerState.ACTIVE)
                                            .keyStore(IssuerKeyStore.DATABASE)
                                            .publicKeySha256("ab".repeat(32))
                                            .csr("csr")
                                            .certificate("cert")
                                            .chain("chain")
                                            .fingerprint("cd".repeat(32))
                                            .notBefore(NOW.minusSeconds(3600))
                                            .notAfter(end)
                                            .createdAt(NOW.minusSeconds(3600))
                                            .activatedAt(NOW.minusSeconds(3600))
                                            .build());
                        });
    }

    private UserCertificateService certificates(List<UserCertificate> list) {
        return (UserCertificateService)
                Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[] {UserCertificateService.class},
                        (proxy, method, args) -> {
                            if (method.getName().equals("forUser")) {
                                return list;
                            }

                            throw new UnsupportedOperationException(method.getName());
                        });
    }

    /** Cluster 1 answers, 2 fails, 3 answers only after the limit. */
    private RightsService rights(CountDownLatch bothStarted) {
        return (RightsService)
                Proxy.newProxyInstance(
                        getClass().getClassLoader(),
                        new Class<?>[] {RightsService.class},
                        (proxy, method, args) -> {
                            if (!method.getName().equals("me")) {
                                throw new UnsupportedOperationException(method.getName());
                            }

                            long cluster = (Long) args[2];
                            asked.add(cluster);

                            if (cluster == 2) {
                                throw new RefusedException(
                                        RefusedException.Reason.CONNECTION_FAILED, "down");
                            }

                            bothStarted.countDown();

                            if (cluster == 3) {
                                release.await(10, TimeUnit.SECONDS);
                            }

                            return Rights.unknown(cluster, "spiffe://example.org/u", NOW);
                        });
    }

    private static UserCertificate certificate(long cluster, boolean key, Instant notAfter) {
        CertificateInfo info =
                CertificateInfo.builder()
                        .spiffeId("spiffe://example.org/u")
                        .subject("CN=x")
                        .issuer("CN=x")
                        .serialNumber("1")
                        .notBefore(NOW.minusSeconds(60))
                        .notAfter(notAfter)
                        .fingerprintSha256("ab".repeat(32))
                        .chainLength(1)
                        .keyAlgorithm("EC P-256")
                        .build();
        return UserCertificate.builder(9, cluster)
                .info(info)
                .certificate("pem")
                .privateKey(key ? "sealed" : null)
                .adminAll(true)
                .createdAt(NOW)
                .updatedAt(NOW)
                .build();
    }
}
