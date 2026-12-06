package com.ratchetrelay.ui.config.impl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.crypto.CertificateMinter;
import com.ratchetrelay.ui.crypto.DatabaseIssuerKey;
import com.ratchetrelay.ui.crypto.IssuerSigner;
import com.ratchetrelay.ui.crypto.SessionKeyManager;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.certificate.CertificateInfo;
import com.ratchetrelay.ui.model.certificate.SessionCertificate;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.cluster.ClusterMode;
import com.ratchetrelay.ui.model.cluster.ClusterState;
import com.ratchetrelay.ui.model.setting.AccessSetting;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.IssuerService;
import com.ratchetrelay.ui.support.AccessTimes;
import java.lang.reflect.Proxy;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * {@link SessionCertificatesImpl} (u5.md section 3.2): made once for concurrent callers, kept,
 * renewed at two thirds of its life (a test clock), cut to the enrollment's and the intermediate's
 * ends, another user's never handed out, the first audited and renewals not, failures leaving
 * nothing, and the drops. Also {@link SessionKeyManager} over it.
 */
public class SessionCertificatesImplTest {

    private static final String ANN = "spiffe://example.org/user/ann";
    private static final TestIssuerChains.Ca CA =
            TestIssuerChains.clientCa("clients-ca", Duration.ofDays(400));

    private final MutableClock clock =
            new MutableClock(Instant.now().truncatedTo(ChronoUnit.SECONDS));
    private final DatabaseIssuerKey key = DatabaseIssuerKey.generate(new SecureRandom());
    private final Map<String, UserCertificate> enrollments = new HashMap<>();
    private final List<AuditEvent> audited = new ArrayList<>();
    private final AtomicInteger signers = new AtomicInteger();
    private X509Certificate intermediate = intermediateUntil(Duration.ofDays(90));
    private long minutes = 60;

    @Test
    void madeOnceKeptAndRenewedAtTwoThirds() {
        SessionCertificatesImpl certificates = certificates();
        enroll(1, 7, Duration.ofDays(30));
        Instant start = clock.instant();

        SessionCertificate first = certificates.current("s", 1, cluster(7));
        assertEquals(start.plus(Duration.ofMinutes(60)), first.notAfter());
        assertEquals(start.plus(Duration.ofMinutes(40)), first.renewAt());
        assertEquals(List.of(first.certificate(), intermediate), first.chain());
        assertEquals(1, audited.size());
        AuditEvent row = audited.get(0);
        assertEquals("certificate.session-issued", row.action());
        assertEquals(AuditOutcome.OK, row.outcome());
        assertEquals(ANN, row.principal().orElseThrow());
        assertEquals(7L, row.clusterId().orElseThrow());
        assertEquals(first.serialHex(), row.details().get("serial"));

        clock.move(Duration.ofMinutes(39));
        assertSame(first, certificates.current("s", 1, cluster(7)), "not due yet");
        assertEquals(first, certificates.find("s", 7).orElseThrow());

        clock.move(Duration.ofMinutes(1));
        SessionCertificate renewed = certificates.current("s", 1, cluster(7));
        assertNotEquals(first.serial(), renewed.serial());
        assertEquals(clock.instant().plus(Duration.ofMinutes(60)), renewed.notAfter());
        assertEquals(1, audited.size(), "renewals are not audited");
        assertEquals(2, signers.get(), "the key opened at each issuance");
        assertEquals(1, certificates.size());
    }

    @Test
    void theLifetimeIsCutToTheEnrollmentAndTheIntermediate() {
        SessionCertificatesImpl certificates = certificates();
        enroll(1, 7, Duration.ofMinutes(10));
        assertEquals(
                clock.instant().plus(Duration.ofMinutes(10)),
                certificates.current("s", 1, cluster(7)).notAfter());

        intermediate = intermediateUntil(Duration.ofMinutes(20));
        enroll(1, 8, Duration.ofDays(30));
        SessionCertificate cut = certificates.current("s", 1, cluster(8));
        assertEquals(intermediate.getNotAfter().toInstant(), cut.notAfter());

        minutes = 5;
        enroll(1, 9, Duration.ofDays(30));
        intermediate = intermediateUntil(Duration.ofDays(90));
        SessionCertificate shorter = certificates.current("s", 1, cluster(9));
        assertEquals(clock.instant().plus(Duration.ofMinutes(5)), shorter.notAfter());
        assertEquals(clock.instant().plus(Duration.ofSeconds(200)), shorter.renewAt());
    }

    @Test
    void anotherUsersCertificateIsNeverHandedOut() {
        SessionCertificatesImpl certificates = certificates();
        enroll(1, 7, Duration.ofDays(30));
        enroll(2, 7, Duration.ofDays(30));
        SessionCertificate ann = certificates.current("s", 1, cluster(7));
        SessionCertificate other = certificates.current("s", 2, cluster(7));
        assertEquals(2, other.userId());
        assertNotEquals(ann.serial(), other.serial());
        assertEquals(2, audited.size(), "a new user's first certificate is audited");
    }

    @Test
    void concurrentCallersWaitForOne() throws Exception {
        SessionCertificatesImpl certificates = certificates();
        enroll(1, 7, Duration.ofDays(30));
        CountDownLatch go = new CountDownLatch(1);
        List<Future<SessionCertificate>> made = new ArrayList<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            for (int i = 0; i < 8; i++) {
                made.add(
                        pool.submit(() -> {
                            go.await();
                            return certificates.current("s", 1, cluster(7));
                        }));
            }

            go.countDown();

            for (Future<SessionCertificate> f : made) {
                assertSame(made.get(0).get(), f.get());
            }
        }

        assertEquals(1, signers.get());
        assertEquals(1, audited.size());
    }

    @Test
    void aFailureLeavesNothingAndIsAudited() {
        SessionCertificatesImpl certificates = certificates();
        RefusedException e =
                assertThrows(
                        RefusedException.class, () -> certificates.current("s", 1, cluster(7)));
        assertEquals(RefusedException.Reason.NO_CERTIFICATE, e.reason());
        assertEquals(true, e.properties().get("enroll"));
        assertEquals(0, certificates.size());
        assertTrue(certificates.find("s", 7).isEmpty());
        assertEquals(AuditOutcome.FAILED, audited.get(0).outcome());
        assertEquals("no-certificate", audited.get(0).details().get("reason"));
    }

    @Test
    void theDrops() {
        SessionCertificatesImpl certificates = certificates();

        for (long user = 1; user <= 2; user++) {
            for (long cluster = 7; cluster <= 8; cluster++) {
                enroll(user, cluster, Duration.ofDays(30));
            }
        }

        fill(certificates);
        certificates.drop("s1");
        assertEquals(4, certificates.size());
        assertTrue(certificates.find("s1", 7).isEmpty());

        fill(certificates);
        certificates.dropUser(1, "s3");
        assertEquals(4, certificates.size(), "user 1 kept in s3 only, user 2 in s2");
        assertTrue(certificates.find("s1", 7).isEmpty());

        fill(certificates);
        certificates.dropUserCluster(2, 8);
        assertEquals(4, certificates.size());
        assertTrue(certificates.find("s2", 8).isEmpty());

        fill(certificates);
        certificates.dropCluster(7);
        assertEquals(2, certificates.size());
        assertTrue(certificates.find("s3", 7).isEmpty());
        assertTrue(certificates.find("s3", 8).isPresent());
    }

    @Test
    void theKeyManagerReadsTheCurrentCertificate() {
        SessionCertificatesImpl certificates = certificates();
        enroll(1, 7, Duration.ofDays(30));
        SessionKeyManager keys = new SessionKeyManager(() -> certificates.find("s", 7));
        assertNull(keys.chooseClientAlias(new String[] {"EC"}, null, null), "none made yet");

        SessionCertificate first = certificates.current("s", 1, cluster(7));
        assertNull(keys.chooseClientAlias(new String[] {"RSA"}, null, null), "not its type");
        String alias = keys.chooseClientAlias(new String[] {"EC"}, null, null);

        // Renewed between the JDK's calls: the alias chosen still gives the matching pair.
        clock.move(Duration.ofMinutes(41));
        SessionCertificate renewed = certificates.current("s", 1, cluster(7));
        assertEquals(first.privateKey(), keys.getPrivateKey(alias));
        assertArrayEquals(
                first.chain().toArray(new X509Certificate[0]), keys.getCertificateChain(alias));

        // The next handshake presents the renewed one.
        String next = keys.chooseClientAlias(new String[] {"EC"}, null, null);
        assertNotEquals(alias, next);
        assertEquals(renewed.certificate(), keys.getCertificateChain(next)[0]);
        assertEquals(renewed.privateKey(), keys.getPrivateKey(next));

        certificates.drop("s");
        assertNull(keys.chooseClientAlias(new String[] {"EC"}, null, null), "dropped");
        assertNull(keys.chooseServerAlias("EC", null, null), "never a server");
    }

    /** Sessions s1 to s3: s1 user 1 on 7, s2 user 2 on 7 and 8, s3 user 1 on 7 and 8. */
    private void fill(SessionCertificatesImpl certificates) {
        certificates.current("s1", 1, cluster(7));
        certificates.current("s2", 2, cluster(7));
        certificates.current("s2", 2, cluster(8));
        certificates.current("s3", 1, cluster(7));
        certificates.current("s3", 1, cluster(8));
    }

    private SessionCertificatesImpl certificates() {
        return new SessionCertificatesImpl(
                stub(
                        UserCertRepository.class,
                        "find",
                        args -> Optional.ofNullable(enrollments.get(args[0] + ":" + args[1]))),
                stub(
                        IssuerService.class,
                        "signer",
                        args -> {
                            signers.incrementAndGet();
                            return new IssuerSigner(1, (long) args[0], key, intermediate, "f0");
                        }),
                new CertificateMinter(clock, new SecureRandom()),
                stub(
                        AccessSettingService.class,
                        "current",
                        args ->
                                AccessTimes.builder()
                                        .set(AccessSetting.SESSION_CERT_MINUTES, minutes)
                                        .build()),
                stub(
                        AuditService.class,
                        "record",
                        args -> {
                            synchronized (audited) {
                                audited.add((AuditEvent) args[0]);
                            }

                            return null;
                        }),
                clock);
    }

    private void enroll(long userId, long clusterId, Duration left) {
        Instant now = clock.instant();
        enrollments.put(
                userId + ":" + clusterId,
                UserCertificate.builder(userId, clusterId)
                        .info(
                                CertificateInfo.builder()
                                        .spiffeId(ANN)
                                        .subject("CN=ann")
                                        .issuer("CN=clients-ca")
                                        .serialNumber("1")
                                        .notBefore(now.minus(Duration.ofDays(1)))
                                        .notAfter(now.plus(left))
                                        .fingerprintSha256("ab".repeat(32))
                                        .chainLength(1)
                                        .keyAlgorithm("EC P-256")
                                        .build())
                        .certificate("unused")
                        .adminAll(false)
                        .createdAt(now)
                        .updatedAt(now)
                        .build());
    }

    private X509Certificate intermediateUntil(Duration left) {
        return TestIssuerChains.intermediate(CA, key.publicKey())
                .domain("example.org")
                .dates(clock.instant().minus(Duration.ofHours(1)), clock.instant().plus(left))
                .make();
    }

    private static Cluster cluster(long id) {
        Instant now = Instant.now();
        return Cluster.builder()
                .id(id)
                .name("c" + id)
                .mode(ClusterMode.ISSUED)
                .state(ClusterState.ACTIVE)
                .nodes(List.of("n1.example:7443"))
                .serverCa("unused")
                .serverIdentity("spiffe://example.org/node/*")
                .createdAt(now)
                .updatedAt(now)
                .build();
    }

    private static <T> T stub(Class<T> type, String method, Answer answer) {
        return type.cast(
                Proxy.newProxyInstance(
                        SessionCertificatesImplTest.class.getClassLoader(),
                        new Class<?>[] {type},
                        (proxy, m, args) -> {
                            if (m.getName().equals(method)) {
                                return answer.apply(args);
                            }

                            throw new UnsupportedOperationException(m.getName());
                        }));
    }

    /** What a stubbed method answers. */
    @FunctionalInterface
    private interface Answer {

        Object apply(Object[] args);
    }

    /** A clock the test moves. */
    private static final class MutableClock extends Clock {

        private final AtomicReference<Instant> now;

        private MutableClock(Instant start) {
            this.now = new AtomicReference<>(start);
        }

        void move(Duration by) {
            now.updateAndGet(i -> i.plus(by));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }
}
