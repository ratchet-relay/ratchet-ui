package com.ratchetrelay.ui;

import static com.ratchetrelay.ui.RunningUi.expect;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.client.admin.AclChange;
import com.ratchetrelay.client.admin.AclRule;
import com.ratchetrelay.client.admin.Acls;
import com.ratchetrelay.test.LocalCluster;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.certificate.CertificateInfo;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.impl.CertificateUploadServiceImpl;
import com.ratchetrelay.ui.support.SpiffeIds;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * A UI ready for cluster tests: set up with local accounts only (open registration, mail off), the
 * first account {@code root} with a passphrase (so the default browser's session is unlocked).
 * Against a server, setup ends through step 10 ({@link #setUpThroughFirstCluster}) and root is a
 * real admin; without one, setup is finished by hand ({@link #setUp}) and admins are named through
 * {@link TestUiAdmins}.
 */
public final class ClusterFixture {

    /** Every local account's password here. */
    public static final String PASSWORD = "correct horse battery";

    private ClusterFixture() {}

    /**
     * Sets up the UI through step 9 and finishes setup by hand; the default browser is {@code
     * root}, signed in and unlocked.
     *
     * @param ui the UI
     * @return root's user id
     */
    public static long setUp(RunningUi ui) {
        long root = setUpThroughFirstAccount(ui);
        ui.bean(Database.class)
                .jdbc()
                .sql("UPDATE install SET state = 'DONE' WHERE id = 1")
                .update();
        return root;
    }

    /**
     * The wizard through the unlock step, in its order without e-mail verification, from the
     * default browser's setup session: the public URL is the UI's own address, the master key's
     * copy confirmed, local accounts and any domain, {@code root} (signed in), open registration,
     * no recovery clearing, mail off, a passphrase (unlocked).
     *
     * @param ui the UI
     * @return root's user id
     */
    public static long setUpThroughFirstAccount(RunningUi ui) {
        ui.setupThroughMasterKey(ui.baseUrl());
        expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}"));
        expect(200, ui.put("/api/setup/authentication", "{\"allowedDomains\":[]}"));
        expect(201, ui.post("/api/setup/first-account", account("root")));
        expect(200, ui.put("/api/setup/registration", "{\"mode\":\"open\"}"));
        expect(200, ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":false}"));
        expect(200, ui.put("/api/setup/smtp", "{\"enabled\":false}"));
        expect(204, ui.put("/api/session/passphrase", passphrase(RunningUi.PASSPHRASE)));
        return expect(200, ui.get("/api/session")).json().get("id").asLong();
    }

    /**
     * Sets the UI up through step 10: grants admin on {@code *} to {@link LocalRrd#CLIENT_ID} (a
     * real rule), then adds the cluster {@code prod} with its certificate. Root is then a UI admin
     * through the real check.
     *
     * @param ui the UI
     * @param rrd the server
     * @return the cluster's id
     */
    public static long setUpThroughFirstCluster(RunningUi ui, LocalRrd rrd) {
        setUpThroughFirstAccount(ui);
        grant(rrd, LocalRrd.CLIENT_ID, "*", AclAction.values());
        expect(201, ui.post("/api/setup/first-cluster", clusterBody(rrd, "prod", "client")));
        return expect(200, ui.get("/api/clusters")).json().get(0).get("id").asLong();
    }

    /**
     * Steps 2 to 10 against clustered nodes, as {@link #setUpThroughFirstCluster(RunningUi,
     * LocalRrd)} does against one: {@link LocalRrd#CLIENT_ID} gets a real {@code *:all} rule, and
     * the cluster entry lists the nodes given as its seeds.
     *
     * @param ui the UI
     * @param cluster the founded cluster
     * @param seeds the nodes the cluster entry lists
     * @return the cluster's id
     */
    public static long setUpThroughFirstCluster(
            RunningUi ui, LocalCluster cluster, List<LocalRrd> seeds) {
        setUpThroughFirstAccount(ui);

        try (RatchetClient admin = cluster.client()) {
            Acls acls = admin.admin().acls();
            acls.change(
                    AclChange.from(acls.list()).grant(LocalRrd.CLIENT_ID, "*", AclAction.values()));
        }

        List<String> nodes = new ArrayList<>();

        for (LocalRrd n : seeds) {
            nodes.add(n.address().toString());
            awaitAdminRule(cluster, n);
        }

        LocalRrd first = seeds.get(0);
        expect(
                201,
                ui.post(
                        "/api/setup/first-cluster",
                        clusterBody(
                                "prod",
                                nodes,
                                read(first, "client/server-ca.crt"),
                                null,
                                read(first, "client/client.crt"),
                                read(first, "client/client.key"))));
        return expect(200, ui.get("/api/clusters")).json().get(0).get("id").asLong();
    }

    /**
     * Waits until a node's ACL table holds the {@code *:all} rule of {@link LocalRrd#CLIENT_ID}: a
     * follower applies a committed change a moment after the leader answered, and the wizard may
     * read from any seed.
     */
    private static void awaitAdminRule(LocalCluster cluster, LocalRrd node) {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();

        try (RatchetClient c =
                RatchetClient.builder()
                        .tls(cluster.clientTls())
                        .node(node.address().toString())
                        .maxRedirects(0)
                        .build()) {
            for (; ; ) {
                for (AclRule r : c.admin().acls().list(LocalRrd.CLIENT_ID).rules()) {
                    if (r.topicPattern().equals("*") && r.actions().contains(AclAction.ADMIN)) {
                        return;
                    }
                }

                if (System.nanoTime() > deadline) {
                    throw new IllegalStateException(
                            node.address() + " never showed the admin rule:\n" + cluster.logs());
                }

                Thread.sleep(50);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /**
     * A cluster body for the server, with a PEM certificate of {@code rrd}'s client directory.
     *
     * @param rrd the server
     * @param name the cluster's name
     * @param who {@code client}, {@code peer} or {@code stranger}
     * @return the JSON
     */
    public static String clusterBody(LocalRrd rrd, String name, String who) {
        return clusterBody(
                name,
                List.of(rrd.address().toString()),
                read(rrd, "client/server-ca.crt"),
                null,
                read(rrd, "client/" + who + ".crt"),
                read(rrd, "client/" + who + ".key"));
    }

    /**
     * Grants rights through the SDK, as the server's bootstrap admin ({@link LocalRrd#CLIENT_ID}
     * while no rule gives it admin, then through its rule).
     *
     * @param rrd the server
     * @param principal the principal
     * @param topic the topic pattern
     * @param actions the actions
     */
    public static void grant(LocalRrd rrd, String principal, String topic, AclAction... actions) {
        try (RatchetClient admin =
                RatchetClient.builder()
                        .node(rrd.address().toString())
                        .tls(rrd.clientTls())
                        .build()) {
            Acls acls = admin.admin().acls();
            acls.change(AclChange.from(acls.list()).grant(principal, topic, actions));
        }
    }

    /**
     * Revokes rights through the SDK, as {@link LocalRrd#CLIENT_ID}.
     *
     * @param rrd the server
     * @param principal the principal
     * @param topic the topic pattern
     * @param actions the actions
     */
    public static void revoke(LocalRrd rrd, String principal, String topic, AclAction... actions) {
        try (RatchetClient admin =
                RatchetClient.builder()
                        .node(rrd.address().toString())
                        .tls(rrd.clientTls())
                        .build()) {
            Acls acls = admin.admin().acls();
            acls.change(AclChange.from(acls.list()).revoke(principal, topic, actions));
        }
    }

    /**
     * @param rrd the server
     * @param file a file under its directory
     * @return the file's text
     */
    public static String read(LocalRrd rrd, String file) {
        try {
            return Files.readString(rrd.file(file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Registers a local user in a fresh browser and sets their passphrase (the session is then
     * unlocked).
     *
     * @param ui the UI
     * @param name the user name
     * @return the user's browser
     */
    public static RunningUi.Browser user(RunningUi ui, String name) {
        RunningUi.Browser b = ui.freshClient();
        expect(201, b.post("/api/auth/register", account(name)));

        if (b.get("/api/session").status() != 200) {
            expect(200, b.post("/api/auth/login", account(name)));
        }

        expect(204, b.put("/api/session/passphrase", passphrase(RunningUi.PASSPHRASE)));
        return b;
    }

    /**
     * Signs an existing local user in from a new browser and unlocks the session with the
     * passphrase {@link #user} set.
     *
     * @param ui the UI
     * @param name the user name
     * @return the user's new browser, signed in and unlocked
     */
    public static RunningUi.Browser signIn(RunningUi ui, String name) {
        RunningUi.Browser b = ui.freshClient();
        expect(200, b.post("/api/auth/login", account(name)));
        expect(
                200,
                b.post(
                        "/api/session/unlock",
                        "{\"method\":\"passphrase\",\"passphrase\":\""
                                + RunningUi.PASSPHRASE
                                + "\"}"));
        return b;
    }

    /**
     * @param b the browser
     * @return its user's id
     */
    public static long id(RunningUi.Browser b) {
        return expect(200, b.get("/api/session")).json().get("id").asLong();
    }

    /**
     * A cluster body for {@code POST /api/clusters}, with a PEM certificate.
     *
     * @param name the name
     * @param nodes the nodes
     * @param serverCa the server CA, PEM
     * @param identity the server identity, or null
     * @param certPem the certificate chain, PEM
     * @param keyPem the key, PEM
     * @return the JSON
     */
    public static String clusterBody(
            String name,
            List<String> nodes,
            String serverCa,
            String identity,
            String certPem,
            String keyPem) {
        return "{\"name\":"
                + json(name)
                + ",\"mode\":\"uploaded\",\"nodes\":"
                + array(nodes)
                + ",\"serverCa\":"
                + json(serverCa)
                + (identity == null ? "" : ",\"serverIdentity\":" + json(identity))
                + ",\"certificate\":"
                + pemBody(certPem, keyPem)
                + "}";
    }

    /**
     * A cluster body for {@code POST /api/clusters} in mode {@code issued} (no certificate).
     *
     * @param name the name
     * @param nodes the nodes
     * @param serverCa the server CA, PEM
     * @param trustDomain the trust domain, or null
     * @return the JSON
     */
    public static String issuedBody(
            String name, List<String> nodes, String serverCa, String trustDomain) {
        return "{\"name\":"
                + json(name)
                + ",\"mode\":\"issued\",\"nodes\":"
                + array(nodes)
                + ",\"serverCa\":"
                + json(serverCa)
                + (trustDomain == null ? "" : ",\"trustDomain\":" + json(trustDomain))
                + "}";
    }

    /**
     * Stores a D enrollment directly, as U5b-2's enrollment will: a certificate row with no key for
     * the leaf's SPIFFE ID and dates (until enrollment comes, U5b-1's tests insert it).
     *
     * @param ui the UI
     * @param userId the user
     * @param clusterId the cluster, mode {@code issued}
     * @param chain the enrolled certificate, leaf first
     * @param admin the stored proof of admin on {@code *}
     */
    public static void enroll(
            RunningUi ui, long userId, long clusterId, List<X509Certificate> chain, boolean admin) {
        X509Certificate leaf = chain.get(0);
        Instant now = Instant.now();
        ui.bean(UserCertRepository.class)
                .save(
                        UserCertificate.builder(userId, clusterId)
                                .info(
                                        CertificateInfo.builder()
                                                .spiffeId(SpiffeIds.principal(leaf).orElseThrow())
                                                .subject(leaf.getSubjectX500Principal().getName())
                                                .issuer(leaf.getIssuerX500Principal().getName())
                                                .serialNumber(leaf.getSerialNumber().toString(16))
                                                .notBefore(leaf.getNotBefore().toInstant())
                                                .notAfter(leaf.getNotAfter().toInstant())
                                                .fingerprintSha256(
                                                        CertificateUploadServiceImpl.fingerprint(
                                                                leaf))
                                                .chainLength(chain.size())
                                                .keyAlgorithm("EC P-256")
                                                .build())
                                .certificate(TestCertificates.pem(chain))
                                .adminAll(admin)
                                .rightsCheckedAt(admin ? now : null)
                                .createdAt(now)
                                .updatedAt(now)
                                .build());
    }

    /**
     * Makes a pending cluster active directly (U5b-2's activation, until it comes).
     *
     * @param ui the UI
     * @param clusterId the cluster
     */
    public static void activate(RunningUi ui, long clusterId) {
        ui.bean(Database.class)
                .jdbc()
                .sql("UPDATE cluster SET state = 'active' WHERE id = :id")
                .param("id", clusterId)
                .update();
    }

    /**
     * A cluster body for {@code PUT /api/clusters/{id}}.
     *
     * @param name the name
     * @param nodes the nodes
     * @param serverCa the server CA, PEM
     * @return the JSON
     */
    public static String changeBody(String name, List<String> nodes, String serverCa) {
        return "{\"name\":"
                + json(name)
                + ",\"nodes\":"
                + array(nodes)
                + ",\"serverCa\":"
                + json(serverCa)
                + "}";
    }

    /**
     * @param certPem the chain, PEM
     * @param keyPem the key, PEM
     * @return a PEM certificate body
     */
    public static String pemBody(String certPem, String keyPem) {
        return "{\"format\":\"pem\",\"certificate\":"
                + json(certPem)
                + ",\"privateKey\":"
                + json(keyPem)
                + "}";
    }

    /**
     * @param p12 the PKCS#12 bytes
     * @param password its password
     * @return a PKCS#12 certificate body
     */
    public static String pkcs12Body(byte[] p12, String password) {
        return "{\"format\":\"pkcs12\",\"pkcs12\":\""
                + Base64.getEncoder().encodeToString(p12)
                + "\",\"password\":"
                + json(password)
                + "}";
    }

    /**
     * @param value text
     * @return it as a JSON string
     */
    public static String json(String value) {
        StringBuilder out = new StringBuilder("\"");

        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                default -> out.append(c);
            }
        }

        return out.append('"').toString();
    }

    private static String array(List<String> values) {
        StringBuilder out = new StringBuilder("[");

        for (String v : values) {
            out.append(out.length() == 1 ? "" : ",").append(json(v));
        }

        return out.append(']').toString();
    }

    private static String account(String name) {
        return "{\"userName\":\"" + name + "\",\"password\":\"" + PASSWORD + "\"}";
    }

    private static String passphrase(String value) {
        return "{\"passphrase\":\"" + value + "\"}";
    }
}
