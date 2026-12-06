package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.ClusterFixture.issuedBody;
import static com.ratchetrelay.ui.RunningUi.expect;
import static com.ratchetrelay.ui.controller.IssuerApiTest.chain;
import static com.ratchetrelay.ui.controller.IssuerApiTest.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.config.ClientPool;
import com.ratchetrelay.ui.config.SessionCertificates;
import com.ratchetrelay.ui.crypto.CertificateMinter;
import com.ratchetrelay.ui.crypto.DatabaseIssuerKey;
import com.ratchetrelay.ui.model.certificate.ClientKey;
import com.ratchetrelay.ui.model.certificate.SessionCertificate;
import com.ratchetrelay.ui.support.Pem;
import com.ratchetrelay.ui.support.SpiffeIds;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * Session certificates against a real server (u5.md section 10, U5b-1): the UI's CSR signed by the
 * real {@code rr_certgen intermediate} with a client CA the test adds to the file {@code rrd}
 * trusts ({@link LocalRrd}'s own has pathlen 0, as the server's installer makes it, which no
 * intermediate under it can pass), the enrollment row inserted directly (until U5b-2), then calls
 * as the user over a session certificate. The server takes it only if the leaf and the intermediate
 * are both sent. The key manager is read at each handshake: after a restart of the server the same
 * client reconnects, refused with a certificate the server does not trust, and taken once the call
 * has renewed it. A rekey's upload closes the clients; the next call works under the new
 * intermediate. Skipped, with a message, when {@code rrd} is not built or {@code rr_certgen} has no
 * {@code intermediate} command.
 */
public class SessionCertificateIT {

    @TempDir Path temp;

    private static final TestIssuerChains.Ca CA =
            TestIssuerChains.clientCa("ui-test-clients-ca", Duration.ofDays(30));

    private LocalRrd rrd;
    private Path caPem;
    private Path caKey;
    private String certgen;

    @BeforeEach
    void startServer() throws Exception {
        Assumptions.assumeTrue(
                LocalRrd.isAvailable(),
                "rrd and rr_certgen are not built: set -Dratchet.server to a "
                        + "built server repository (SessionCertificateIT skipped)");
        certgen = IssuerIT.certgen();
        Assumptions.assumeTrue(
                IssuerIT.run(List.of(certgen, "--help"), temp).contains("intermediate --csr"),
                "rr_certgen has no intermediate command (older than server 8f60c54):"
                        + " SessionCertificateIT skipped");
        caPem = temp.resolve("test-clients-ca.pem");
        caKey = temp.resolve("test-clients-ca.key");
        rrd = LocalRrd.start();
        // LocalRrd's client CA has pathlen 0, as the server's installer makes it, so nothing under
        // an intermediate it signs verifies. A second client CA without one is added to the file
        // rrd trusts, and the tool signs the UI's intermediates with it.
        Files.writeString(caPem, TestIssuerChains.pem(CA.certificate()));
        Files.writeString(
                caKey, TestCertificates.block("PRIVATE KEY", CA.key().getPrivate().getEncoded()));
        Files.setPosixFilePermissions(caKey, PosixFilePermissions.fromString("rw-------"));
        Path served = rrd.file("tls/clients-ca.pem");
        Files.writeString(served, Files.readString(served) + Files.readString(caPem));
        rrd.stop();
        rrd.restart();
    }

    @AfterEach
    void stopServer() throws Exception {
        if (rrd != null) {
            rrd.close();
        }
    }

    @Test
    void callsOverSessionCertificates() throws Exception {
        String domain = SpiffeIds.trustDomain(LocalRrd.CLIENT_ID);

        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            // Root is admin on * through a real rule (step 10 on B), so a UI admin.
            ClusterFixture.setUpThroughFirstCluster(ui, rrd);
            long root = ClusterFixture.id(ui.browser());
            JsonNode created =
                    expect(
                                    201,
                                    ui.post(
                                            "/api/clusters",
                                            issuedBody(
                                                    "issued",
                                                    List.of(rrd.address().toString()),
                                                    ClusterFixture.read(
                                                            rrd, "client/server-ca.crt"),
                                                    domain)))
                            .json();
            long id = created.get("cluster").get("id").asLong();
            X509Certificate firstIntermediate =
                    upload(ui, id, created.get("issuer").get("waiting"), "first");
            ClusterFixture.activate(ui, id);
            List<X509Certificate> enrolled =
                    Pem.certificates(Files.readString(rrd.file("client/client.crt")), "enrolled");
            ClusterFixture.enroll(ui, root, id, enrolled, true);
            String path = "/api/clusters/" + id;

            // The server takes the session certificate: it was sent with its intermediate.
            JsonNode me = expect(200, ui.get(path + "/me?refresh=true")).json();
            assertEquals(LocalRrd.CLIENT_ID, me.get("principal").asString());
            assertTrue(me.get("admin").asBoolean(), "the real rule, read over the session cert");
            expect(200, ui.get(path + "/groups"));
            String session = ui.browser().cookie("JSESSIONID");
            SessionCertificates certificates = ui.bean(SessionCertificates.class);
            SessionCertificate first = certificates.find(session, id).orElseThrow();
            assertEquals(firstIntermediate, first.intermediate());
            assertEquals(1, find(ui, "certificate.session-issued").size());
            RatchetClient client = pooled(ui, session, root, id);

            // The key manager is read at each handshake: with a certificate from an issuer the
            // server does not trust, the same client's reconnect is refused.
            certificates.put(session, stranger(ui, first));
            rrd.stop();
            rrd.restart();
            int refused = ui.get(path + "/groups").status();
            assertTrue(refused >= 400, "refused with an untrusted session certificate: " + refused);

            // Due for renewal: the call renews it first, and the reconnect presents the new one.
            certificates.put(
                    session, first.toBuilder().renewAt(Instant.now().minusSeconds(1)).build());
            awaitOk(ui, path + "/groups");
            SessionCertificate renewed = certificates.find(session, id).orElseThrow();
            assertNotEquals(first.serial(), renewed.serial());
            assertNotEquals(
                    first.certificate().getPublicKey(), renewed.certificate().getPublicKey());
            assertSame(client, pooled(ui, session, root, id), "a renewal keeps the client");
            assertTrue(ui.logText().contains("Session certificate renewed"));

            // A rekey: the upload of the new chain closes the cluster's clients and drops its
            // session certificates; the next call works under the new intermediate.
            JsonNode rekeyed =
                    expect(201, ui.post(path + "/issuer/rekey", "")).json().get("waiting");
            X509Certificate second = upload(ui, id, rekeyed, "second");
            assertNotEquals(firstIntermediate, second);
            assertTrue(certificates.find(session, id).isEmpty());
            expect(200, ui.get(path + "/groups"));
            assertEquals(second, certificates.find(session, id).orElseThrow().intermediate());
            assertNotSame(client, pooled(ui, session, root, id), "a new client");
            assertTrue(
                    expect(200, ui.get(path + "/me?refresh=true")).json().get("admin").asBoolean());
            assertEquals(2, find(ui, "certificate.session-issued").size());
        }
    }

    /**
     * The operator's side: signs the waiting CSR with {@code rr_certgen intermediate}, running the
     * command the UI gives, then uploads the chain.
     *
     * @return the intermediate taken
     */
    private X509Certificate upload(RunningUi ui, long id, JsonNode waiting, String dir)
            throws Exception {
        Path operator = Files.createDirectories(temp.resolve("operator-" + dir));
        Files.writeString(
                operator.resolve(waiting.get("csrFile").asString()), waiting.get("csr").asString());
        Path conf = operator.resolve("rr.conf");
        Files.writeString(conf, "[server]\npeer_tls_ca = " + rrd.file("tls/nodes-ca.pem") + "\n");
        List<String> command =
                new ArrayList<>(Arrays.asList(waiting.get("command").asString().split(" ")));
        command.set(0, certgen);
        command.addAll(
                List.of(
                        "--ca-cert=" + caPem,
                        "--ca-key=" + caKey,
                        "--config=" + conf,
                        "--days=1",
                        "--out-dir=" + operator));
        IssuerIT.run(command, operator);
        String pem = Files.readString(operator.resolve(waiting.get("chainFile").asString()));
        expect(200, ui.put("/api/clusters/" + id + "/issuer", chain(pem)));
        return Pem.certificates(pem, "chain").get(0);
    }

    /** A session certificate for the same ID from an issuer the server does not trust. */
    private static SessionCertificate stranger(RunningUi ui, SessionCertificate like) {
        TestIssuerChains.Ca ca = TestIssuerChains.clientCa("stranger-ca", Duration.ofDays(10));
        DatabaseIssuerKey key = DatabaseIssuerKey.generate(new SecureRandom());
        X509Certificate intermediate = TestIssuerChains.intermediate(ca, key.publicKey()).make();
        ClientKey made =
                ui.bean(CertificateMinter.class)
                        .sessionCertificate(key, intermediate, like.spiffeId(), like.notAfter());
        return like.toBuilder()
                .privateKey(made.privateKey())
                .chain(made.chain())
                .serial(made.chain().get(0).getSerialNumber())
                .renewAt(Instant.now().plus(Duration.ofHours(1)))
                .build();
    }

    /** The session's pooled client for the cluster (it must exist). */
    private static RatchetClient pooled(RunningUi ui, String session, long userId, long id) {
        return ui.bean(ClientPool.class)
                .use(
                        session,
                        userId,
                        id,
                        () -> {
                            throw new AssertionError("no pooled client");
                        },
                        Function.identity());
    }

    /** The server may take a moment to answer again after its restart. */
    private static void awaitOk(RunningUi ui, String path) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        RunningUi.Reply last = ui.get(path);

        while (last.status() != 200 && System.nanoTime() < deadline) {
            Thread.sleep(200);
            last = ui.get(path);
        }

        expect(200, last);
    }
}
