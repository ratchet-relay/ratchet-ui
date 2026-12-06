package com.ratchetrelay.ui.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.audit.AuditEvent;
import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.audit.AuditOutcome;
import com.ratchetrelay.ui.audit.AuditQuery;
import com.ratchetrelay.ui.cert.CertificateInfo;
import com.ratchetrelay.ui.cert.UserCertificate;
import com.ratchetrelay.ui.cluster.AddressMapping;
import com.ratchetrelay.ui.cluster.Cluster;
import com.ratchetrelay.ui.cluster.ClusterMode;
import com.ratchetrelay.ui.user.AppUser;
import com.ratchetrelay.ui.user.UserState;
import java.time.Instant;
import java.util.List;

/**
 * The {@code cluster}, {@code cluster_node}, {@code cluster_address_map} and {@code user_cert}
 * tables and the audit's cluster columns (V7), run against whichever database a test opened.
 */
final class ClusterStorageChecks {

    private static final TestCertificates.Made CERT =
            TestCertificates.ec("spiffe://example.org/user/ann").make();

    private ClusterStorageChecks() {}

    static void run(
            UserRepository users,
            ClusterRepository clusters,
            UserCertRepository certs,
            AuditLog audit) {
        Instant now = Instant.ofEpochMilli(1_800_000_000_000L);
        AppUser ann = users.create("Ann", null, false, UserState.ACTIVE, now);
        AppUser gone = users.create("Gone", null, false, UserState.PENDING, now);
        String ca = TestCertificates.pem(CERT.chain());

        Cluster prod =
                clusters.insert(
                        Cluster.builder()
                                .name("Prod")
                                .mode(ClusterMode.UPLOADED)
                                .nodes(List.of("rr2.example.org:7443", "rr1.example.org:7443"))
                                .serverCa(ca)
                                .serverIdentity("spiffe://example.org/node/*")
                                .addressMap(
                                        List.of(
                                                new AddressMapping(
                                                        "10.0.0.5:7443", "rr1.example.org:7443")))
                                .createdBy(gone.id())
                                .createdAt(now)
                                .updatedAt(now)
                                .build());
        assertTrue(prod.id() > 0);
        Cluster read = clusters.find(prod.id()).orElseThrow();
        assertEquals(
                List.of("rr2.example.org:7443", "rr1.example.org:7443"), read.nodes(), "in order");
        assertEquals(1, read.addressMap().size());
        assertEquals(gone.id(), read.createdBy().orElseThrow());
        assertTrue(clusters.nameTaken("PROD", null), "ignoring case");
        assertFalse(clusters.nameTaken("prod", prod.id()), "its own name");
        assertThrows(
                RuntimeException.class,
                () -> clusters.insert(read.toBuilder().name("prod").build()),
                "the unique index on LOWER(name)");

        assertTrue(
                clusters.update(
                        read.toBuilder()
                                .name("Production")
                                .nodes(List.of("rr3.example.org:7443"))
                                .addressMap(List.of())
                                .updatedAt(now.plusSeconds(1))
                                .build()));
        Cluster changed = clusters.find(prod.id()).orElseThrow();
        assertEquals("Production", changed.name());
        assertEquals(List.of("rr3.example.org:7443"), changed.nodes());
        assertTrue(changed.addressMap().isEmpty());
        Cluster other = clusters.insert(read.toBuilder().name("Another").build());
        assertEquals(
                List.of("Another", "Production"),
                clusters.list().stream().map(Cluster::name).toList());

        CertificateInfo info =
                CertificateInfo.builder()
                        .spiffeId("spiffe://example.org/user/ann")
                        .subject("CN=x")
                        .issuer("CN=x")
                        .serialNumber("1")
                        .notBefore(now)
                        .notAfter(now.plusSeconds(3600))
                        .fingerprintSha256("ab".repeat(32))
                        .chainLength(1)
                        .keyAlgorithm("EC P-256")
                        .build();
        UserCertificate c =
                UserCertificate.builder(ann.id(), prod.id())
                        .info(info)
                        .certificate(ca)
                        .privateKey("sealed")
                        .adminAll(false)
                        .createdAt(now)
                        .updatedAt(now)
                        .build();
        assertFalse(certs.hasPrivateKey(ann.id()));
        assertFalse(certs.save(c));
        assertTrue(certs.save(c), "a replace");
        assertTrue(certs.hasPrivateKey(ann.id()));
        UserCertificate stored = certs.find(ann.id(), prod.id()).orElseThrow();
        assertEquals("sealed", stored.privateKey().orElseThrow());
        assertEquals(now.plusSeconds(3600), stored.info().notAfter());
        assertTrue(stored.rightsCheckedAt().isEmpty());
        certs.recordProof(ann.id(), prod.id(), true, now.plusSeconds(9));
        stored = certs.find(ann.id(), prod.id()).orElseThrow();
        assertTrue(stored.adminAll());
        assertEquals(now.plusSeconds(9), stored.rightsCheckedAt().orElseThrow());
        assertTrue(certs.hasAdminProof(ann.id(), now, now), "a proof read since");
        assertTrue(certs.hasAdminProof(ann.id(), now.plusSeconds(9), now));
        assertFalse(certs.hasAdminProof(ann.id(), now.plusSeconds(10), now), "too old");
        assertFalse(certs.hasAdminProof(ann.id(), now, now.plusSeconds(3600)), "expired");
        assertFalse(certs.hasAdminProof(gone.id(), now, now), "another user");
        certs.recordProof(ann.id(), prod.id(), false, now.plusSeconds(10));
        assertFalse(certs.hasAdminProof(ann.id(), now, now), "the proof says no");
        certs.recordProof(ann.id(), prod.id(), true, now.plusSeconds(9));
        certs.save(
                UserCertificate.builder(gone.id(), other.id())
                        .info(info)
                        .certificate(ca)
                        .adminAll(false)
                        .createdAt(now)
                        .updatedAt(now)
                        .build());
        assertFalse(certs.hasPrivateKey(gone.id()), "a row without a key");
        assertEquals(1, certs.forUser(ann.id()).size());
        assertEquals(1, certs.countForCluster(prod.id()));

        assertTrue(users.deletePending(gone.id()));
        assertTrue(
                clusters.find(prod.id()).orElseThrow().createdBy().isEmpty(), "ON DELETE SET NULL");
        assertEquals(
                0, certs.countForCluster(other.id()), "the user's certificates went with them");

        audit.record(
                AuditEvent.builder("cluster.update", AuditOutcome.OK)
                        .userId(ann.id())
                        .clusterId(prod.id())
                        .principal("spiffe://example.org/user/ann")
                        .build());
        List<AuditEvent> events = audit.find(AuditQuery.builder().clusterId(prod.id()).build());
        assertEquals(1, events.size());
        assertEquals(prod.id(), events.get(0).clusterId().orElseThrow());
        assertEquals("spiffe://example.org/user/ann", events.get(0).principal().orElseThrow());

        assertTrue(clusters.delete(prod.id()));
        assertFalse(clusters.delete(prod.id()));
        assertTrue(
                certs.find(ann.id(), prod.id()).isEmpty(),
                "the cluster's certificates went with it");
        assertFalse(certs.delete(ann.id(), prod.id()));
        assertTrue(clusters.delete(other.id()));
        assertEquals(
                1,
                audit.find(AuditQuery.builder().clusterId(prod.id()).build()).size(),
                "events outlive it");
    }
}
