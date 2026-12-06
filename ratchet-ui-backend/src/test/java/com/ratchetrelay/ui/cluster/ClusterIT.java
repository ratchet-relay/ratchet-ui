package com.ratchetrelay.ui.cluster;

import static com.ratchetrelay.ui.ClusterFixture.clusterBody;
import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.client.admin.AclChange;
import com.ratchetrelay.client.admin.Acls;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.audit.AuditEvent;
import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.audit.AuditOutcome;
import com.ratchetrelay.ui.audit.AuditQuery;
import com.ratchetrelay.ui.connect.ClientPool;
import com.ratchetrelay.ui.store.UserCertRepository;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * Clusters, B certificates, the client pool and {@code /me} against a real server ({@link
 * LocalRrd}, one per test). Skipped, with a message, when {@code rrd} and {@code rr_certgen} are
 * not built (see the POM's {@code ratchet.server}). Admins are named through {@code TestUiAdmins}
 * until U3c.
 */
class ClusterIT {

    private static final String PEER = LocalRrd.PEER_ID;

    @TempDir Path temp;

    private LocalRrd rrd;

    @BeforeEach
    void startServer() throws Exception {
        Assumptions.assumeTrue(
                LocalRrd.isAvailable(),
                "rrd and rr_certgen are not built: set -Dratchet.server to a "
                        + "built server repository (ClusterIT skipped)");
        rrd = LocalRrd.start();
    }

    @AfterEach
    void stopServer() throws Exception {
        if (rrd != null) {
            rrd.close();
        }
    }

    @Test
    void addAClusterProvenAdmin() throws Exception {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);

            // No rule yet: the client is admin only through the server's bootstrap admin_principal.
            RunningUi.Reply bootstrap = ui.post("/api/clusters", body("prod", "client"));
            assertEquals(403, bootstrap.status(), bootstrap.body());
            assertEquals("not-admin", bootstrap.json().get("reason").asString());
            assertTrue(
                    bootstrap
                            .json()
                            .get("detail")
                            .asString()
                            .contains("rr_acl create-principal --grant='*:all'"));

            grant(LocalRrd.CLIENT_ID, "*", AclAction.values());
            grant(PEER, "orders.*", AclAction.PUBLISH);
            assertEquals(
                    "not-admin",
                    ui.post("/api/clusters", body("prod", "peer")).json().get("reason").asString());
            RunningUi.Reply stranger = ui.post("/api/clusters", body("prod", "stranger"));
            assertEquals(422, stranger.status(), stranger.body());
            assertEquals("tls-refused", stranger.json().get("reason").asString());
            assertEquals(0, ui.bean(ClientPool.class).size(), "refusals leave no client");

            JsonNode created = expect(201, ui.post("/api/clusters", body("prod", "client"))).json();
            long id = created.get("cluster").get("id").asLong();
            assertEquals(
                    "spiffe://example.org/node/*",
                    created.get("cluster").get("serverIdentity").asString());
            assertTrue(created.get("certificate").get("adminAll").asBoolean());
            assertEquals("EC P-256", created.get("certificate").get("keyAlgorithm").asString());
            assertTrue(created.get("me").get("admin").asBoolean());
            assertEquals(LocalRrd.CLIENT_ID, created.get("me").get("principal").asString());
            assertEquals(1, ui.bean(ClientPool.class).size(), "the check's client is kept");
            assertEquals(
                    "exists",
                    ui.post("/api/clusters", body("PROD", "client"))
                            .json()
                            .get("reason")
                            .asString());

            JsonNode me = expect(200, ui.get("/api/clusters/" + id + "/me")).json();
            assertTrue(me.get("admin").asBoolean());
            assertTrue(me.get("monitor").asBoolean());
            assertEquals("*", me.get("publish").get(0).asString());
            assertEquals(
                    LocalRrd.CLIENT_ID,
                    ui.get("/api/clusters")
                            .json()
                            .get(0)
                            .get("certificate")
                            .get("spiffeId")
                            .asString());

            List<AuditEvent> events =
                    ui.bean(AuditLog.class).find(AuditQuery.builder().clusterId(id).build());
            assertEquals(
                    List.of("certificate.upload", "cluster.create"),
                    events.stream().map(AuditEvent::action).sorted().toList());

            for (AuditEvent e : events) {
                assertEquals(LocalRrd.CLIENT_ID, e.principal().orElseThrow());
            }

            assertEquals(
                    2,
                    expect(200, ui.get("/api/admin/audit?cluster=" + id))
                            .json()
                            .get("items")
                            .size());
            List<AuditEvent> denied =
                    ui.bean(AuditLog.class)
                            .find(
                                    AuditQuery.builder()
                                            .action("cluster.create")
                                            .outcome(AuditOutcome.DENIED)
                                            .build());
            assertEquals(2, denied.size(), "the bootstrap admin and the peer");

            String key = Files.readString(rrd.file("client/client.key")).split("\n")[1];
            assertFalse(ui.logText().contains(key), "the key never reaches the log");
        }
    }

    @Test
    void rightsOfAPublisherAndATopicAdmin() throws Exception {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long id = clusterOf(ui);
            RunningUi.Browser peer = ClusterFixture.user(ui, "peer");
            String path = "/api/clusters/" + id;

            RunningUi.Reply first =
                    peer.put(
                            path + "/certificate",
                            ClusterFixture.pkcs12Body(pkcs12("peer"), "p12-pass"));
            assertEquals(201, first.status(), first.body());
            JsonNode me = first.json().get("me");
            assertTrue(me.get("rightsKnown").asBoolean());
            assertFalse(me.get("admin").asBoolean());
            assertEquals(0, me.get("rules").size());
            assertFalse(first.json().get("certificate").get("adminAll").asBoolean());

            grant(PEER, "orders.*", AclAction.PUBLISH, AclAction.CONSUME);
            assertEquals(
                    0,
                    expect(200, peer.get(path + "/me")).json().get("publish").size(),
                    "cached for a minute");
            me = expect(200, peer.get(path + "/me?refresh=true")).json();
            assertEquals("orders.*", me.get("publish").get(0).asString());
            assertEquals("orders.*", me.get("consume").get(0).asString());
            assertEquals(0, me.get("topicAdmin").size());
            assertEquals(1, me.get("rules").size());

            grant(PEER, "orders.*", AclAction.ADMIN);
            me = expect(200, peer.get(path + "/me?refresh=true")).json();
            assertEquals("orders.*", me.get("topicAdmin").get(0).asString());
            assertFalse(me.get("admin").asBoolean());
            assertFalse(me.get("monitor").asBoolean());

            // A replace answers 200 and closes the old client of every session of that user.
            RunningUi.Reply replaced =
                    peer.put(
                            path + "/certificate",
                            ClusterFixture.pemBody(
                                    Files.readString(rrd.file("client/peer.crt")),
                                    Files.readString(rrd.file("client/peer.key"))));
            assertEquals(200, replaced.status(), replaced.body());
            assertEquals("orders.*", replaced.json().get("me").get("topicAdmin").get(0).asString());
            assertEquals(
                    1,
                    ui.bean(AuditLog.class)
                            .find(AuditQuery.builder().action("certificate.replace").build())
                            .size());

            assertEquals(
                    "not-admin",
                    peer.put(path, ClusterFixture.changeBody("prod2", List.of(node()), serverCa()))
                            .json()
                            .get("reason")
                            .asString(),
                    "a topic admin does not change the cluster");
            assertEquals("not-admin", peer.delete(path).json().get("reason").asString());
            assertEquals(
                    403,
                    peer.post("/api/clusters", body("other", "peer")).status(),
                    "not a UI admin");
        }
    }

    @Test
    void clientsFollowIdleSessionsAndChanges() throws Exception {
        try (RunningUi ui =
                RunningUi.start(
                        temp.resolve("data"),
                        Map.of(
                                "ratchet.ui.cluster.idle-close-seconds",
                                "1",
                                "ratchet.ui.cluster.sweep-seconds",
                                "1"))) {
            long id = clusterOf(ui);
            String path = "/api/clusters/" + id;
            ClientPool pool = ui.bean(ClientPool.class);
            RunningUi.Browser peer = ClusterFixture.user(ui, "peer");
            expect(
                    201,
                    peer.put(
                            path + "/certificate",
                            ClusterFixture.pemBody(
                                    Files.readString(rrd.file("client/peer.crt")),
                                    Files.readString(rrd.file("client/peer.key")))));

            waitFor(() -> pool.size() == 0, "idle clients close");
            expect(200, ui.get(path + "/me?refresh=true"));
            expect(200, peer.get(path + "/me?refresh=true"));
            assertEquals(2, pool.size(), "rebuilt without a new unlock");

            expect(204, peer.post("/api/session/lock", ""));
            assertEquals(1, pool.size(), "lock closes that session's clients");
            assertEquals(423, peer.get(path + "/me?refresh=true").status());
            expect(
                    200,
                    peer.post(
                            "/api/session/unlock",
                            "{\"method\":\"passphrase\",\"passphrase\":\""
                                    + RunningUi.PASSPHRASE
                                    + "\"}"));
            expect(200, peer.get(path + "/me?refresh=true"));
            assertEquals(2, pool.size());

            expect(204, peer.post("/api/session/logout", ""));
            assertEquals(1, pool.size(), "sign-out closes them");

            RunningUi.Browser ann = ClusterFixture.user(ui, "ann");
            expect(
                    201,
                    ann.put(
                            path + "/certificate",
                            ClusterFixture.pemBody(
                                    Files.readString(rrd.file("client/peer.crt")),
                                    Files.readString(rrd.file("client/peer.key")))));
            assertEquals(2, pool.size());
            expect(200, ui.post("/api/admin/users/" + ClusterFixture.id(ann) + "/disable", ""));
            assertEquals(
                    1,
                    pool.size(),
                    "a disabled user's clients close at once, not at their next request");

            JsonNode changed =
                    expect(
                                    200,
                                    ui.put(
                                            path,
                                            ClusterFixture.changeBody(
                                                    "production", List.of(node()), serverCa())))
                            .json();
            assertEquals("production", changed.get("name").asString());
            assertEquals(
                    "spiffe://example.org/node/*",
                    changed.get("serverIdentity").asString(),
                    "kept");
            assertEquals(0, pool.size(), "a cluster change closes every client of it");
            assertEquals(
                    "connection-failed",
                    ui.put(
                                    path,
                                    ClusterFixture.changeBody(
                                            "production", List.of("127.0.0.1:1"), serverCa()))
                            .json()
                            .get("reason")
                            .asString(),
                    "tried before it is saved");
            assertEquals(
                    List.of(node()), List.of(ui.get(path).json().get("nodes").get(0).asString()));

            expect(200, ui.get(path + "/me?refresh=true"));
            assertEquals(1, pool.size());
            expect(204, ui.delete(path + "/certificate"));
            assertEquals(0, pool.size(), "a deleted certificate closes its clients");
        }
    }

    @Test
    void aStoppedServerAndRemovingTheCluster() throws Exception {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long id = clusterOf(ui);
            String path = "/api/clusters/" + id;
            RunningUi.Browser peer = ClusterFixture.user(ui, "peer");
            expect(
                    201,
                    peer.put(
                            path + "/certificate",
                            ClusterFixture.pemBody(
                                    Files.readString(rrd.file("client/peer.crt")),
                                    Files.readString(rrd.file("client/peer.key")))));
            expect(200, ui.get(path + "/me"));
            rrd.stop();
            RunningUi.Reply down = ui.get(path + "/me?refresh=true");
            assertEquals(502, down.status(), down.body());
            assertEquals("connection-failed", down.json().get("reason").asString());

            // The admin's proof is cached (under a minute old), so removing needs no live check.
            expect(204, ui.delete(path));
            assertEquals(0, ui.get("/api/clusters").json().size());
            assertEquals(0, ui.bean(ClientPool.class).size());
            assertTrue(
                    ui.bean(UserCertRepository.class).find(ClusterFixture.id(peer), id).isEmpty(),
                    "every user's certificate goes with it");
            AuditEvent removed =
                    ui.bean(AuditLog.class)
                            .find(AuditQuery.builder().action("cluster.delete").build())
                            .get(0);
            assertEquals("2", removed.details().get("certificates-removed"));
        }
    }

    /**
     * Sets the UI up, grants admin on * to the client ID, and adds the cluster with it; root is a
     * UI admin.
     */
    private long clusterOf(RunningUi ui) throws Exception {
        long root = ClusterFixture.setUp(ui);
        ui.admins().grant(root);
        grant(LocalRrd.CLIENT_ID, "*", AclAction.values());
        return expect(201, ui.post("/api/clusters", body("prod", "client")))
                .json()
                .get("cluster")
                .get("id")
                .asLong();
    }

    private String body(String name, String who) throws Exception {
        return clusterBody(
                name,
                List.of(node()),
                serverCa(),
                null,
                Files.readString(rrd.file("client/" + who + ".crt")),
                Files.readString(rrd.file("client/" + who + ".key")));
    }

    private String node() {
        return rrd.address().toString();
    }

    private String serverCa() throws Exception {
        return Files.readString(rrd.file("client/server-ca.crt"));
    }

    private void grant(String principal, String topic, AclAction... actions) {
        try (RatchetClient admin =
                RatchetClient.builder().node(node()).tls(rrd.clientTls()).build()) {
            Acls acls = admin.admin().acls();
            acls.change(AclChange.from(acls.list()).grant(principal, topic, actions));
        }
    }

    private byte[] pkcs12(String who) throws Exception {
        String pem = Files.readString(rrd.file("client/" + who + ".key"));
        String base64 = pem.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
        PrivateKey key =
                KeyFactory.getInstance("EC")
                        .generatePrivate(
                                new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
        Certificate cert =
                CertificateFactory.getInstance("X.509")
                        .generateCertificate(
                                new ByteArrayInputStream(
                                        Files.readString(rrd.file("client/" + who + ".crt"))
                                                .getBytes(StandardCharsets.US_ASCII)));
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, null);
        store.setKeyEntry(who, key, "p12-pass".toCharArray(), new Certificate[] {cert});
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        store.store(out, "p12-pass".toCharArray());
        return out.toByteArray();
    }

    private static void waitFor(BooleanSupplier condition, String what)
            throws InterruptedException {
        Instant end = Instant.now().plus(Duration.ofSeconds(10));

        while (!condition.getAsBoolean()) {
            if (Instant.now().isAfter(end)) {
                throw new AssertionError("timed out waiting: " + what);
            }

            Thread.sleep(100);
        }
    }
}
