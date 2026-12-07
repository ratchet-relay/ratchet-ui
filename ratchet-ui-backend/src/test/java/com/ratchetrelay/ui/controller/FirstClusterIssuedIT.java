package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.ClusterFixture.issuedBody;
import static com.ratchetrelay.ui.RunningUi.expect;
import static com.ratchetrelay.ui.controller.IssuerApiTest.chain;
import static com.ratchetrelay.ui.controller.IssuerApiTest.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.TestEnrollments;
import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.config.SessionCertificates;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.certificate.SessionCertificate;
import com.ratchetrelay.ui.support.SpiffeIds;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The whole wizard on D against {@code LocalRrd} (u5.md section 4.2, U5c): steps 2 to 9, then step
 * 10 in mode {@code issued}: the pending cluster and its CSR, a restart, the CSR signed by the real
 * {@code rr_certgen intermediate} running the command the UI gives, the first user's enrollment
 * proving admin on {@code *} through a real rule, setup finished, and calls over a session
 * certificate of the lifetime the step stored.
 *
 * <p>Until the server's and {@code ratchet-test}'s client CAs lose {@code pathlen:0} (u5.md "As
 * built: U5b-1"), {@code rrd} also trusts a client CA of the test's own, as {@code EnrollmentIT}
 * does: the tool signs the intermediate with it, and the first user's certificate is under it.
 */
public class FirstClusterIssuedIT {

    private static final TestIssuerChains.Ca CA =
            TestIssuerChains.clientCa("ui-test-clients-ca", Duration.ofDays(30));
    private static final String DOMAIN = SpiffeIds.trustDomain(LocalRrd.CLIENT_ID);
    private static final String STEP = "/api/setup/first-cluster";
    private static final String LOGIN =
            "{\"userName\":\"root\",\"password\":\"" + ClusterFixture.PASSWORD + "\"}";
    private static final String UNLOCK =
            "{\"method\":\"passphrase\",\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}";

    @TempDir Path temp;

    private LocalRrd rrd;
    private Path caPem;
    private Path caKey;
    private String certgen;

    @BeforeEach
    void startServer() throws Exception {
        Assumptions.assumeTrue(
                LocalRrd.isAvailable(),
                "rrd and rr_certgen are not built: set -Dratchet.server to a "
                        + "built server repository (FirstClusterIssuedIT skipped)");
        certgen = IssuerIT.certgen();
        Assumptions.assumeTrue(
                IssuerIT.run(List.of(certgen, "--help"), temp).contains("intermediate --csr"),
                "rr_certgen has no intermediate command (older than server 8f60c54):"
                        + " FirstClusterIssuedIT skipped");
        caPem = temp.resolve("test-clients-ca.pem");
        caKey = temp.resolve("test-clients-ca.key");
        rrd = LocalRrd.start();
        Files.writeString(caPem, TestIssuerChains.pem(CA.certificate()));
        Files.writeString(
                caKey, TestCertificates.block("PRIVATE KEY", CA.key().getPrivate().getEncoded()));
        Files.setPosixFilePermissions(caKey, PosixFilePermissions.fromString("rw-------"));
        Path served = rrd.file("tls/clients-ca.pem");
        Files.writeString(served, Files.readString(served) + Files.readString(caPem));
        // LocalRrd.restart() starts a stopped server only.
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
    void theWizardOnD() throws Exception {
        Path data = temp.resolve("data");
        JsonNode waiting;

        try (RunningUi ui = RunningUi.start(data)) {
            ClusterFixture.setUpThroughFirstAccount(ui);
            // The rule that proves the first user admin on * (only a real rule counts).
            ClusterFixture.grant(rrd, LocalRrd.CLIENT_ID, "*", AclAction.values());
            String body =
                    issuedBody(
                            "prod",
                            List.of(rrd.address().toString()),
                            ClusterFixture.read(rrd, "client/server-ca.crt"),
                            DOMAIN);
            JsonNode added =
                    expect(
                                    201,
                                    ui.post(
                                            STEP,
                                            body.substring(0, body.length() - 1)
                                                    + ",\"sessionCertMinutes\":30}"))
                            .json();
            assertEquals("issuer", added.get("state").asString());
            waiting = added.get("issuer").get("waiting");
        }

        // The operator signs while the UI restarts; the step waits at the chain.
        String pem = sign(waiting);

        try (RunningUi ui = RunningUi.start(data)) {
            RunningUi.Browser b = ui.browser();
            b.openSetupSession();
            assertEquals(403, b.get(STEP).status(), "only the first account's session reads it");
            expect(200, b.post("/api/auth/login", LOGIN));
            assertEquals("issuer", expect(200, b.get(STEP)).json().get("state").asString());
            expect(200, b.post("/api/session/unlock", UNLOCK));
            JsonNode taken = expect(200, b.put(STEP + "/issuer", chain(pem))).json();
            assertEquals("enroll", taken.get("state").asString());
            long id = taken.get("cluster").get("id").asLong();

            // The first user enrolls with LocalRrd's admin ID under the test's client CA.
            TestEnrollments.Leaf root = TestEnrollments.leaf(CA, LocalRrd.CLIENT_ID).make();
            JsonNode challenge = expect(201, b.post(STEP + "/challenge", "")).json();
            JsonNode done =
                    expect(
                                    201,
                                    b.put(
                                            STEP + "/certificate",
                                            TestEnrollments.body(
                                                    challenge.get("challengeId").asString(),
                                                    root.pem(),
                                                    TestEnrollments.sign(
                                                            root.key().getPrivate(),
                                                            TestEnrollments.bytes(challenge)))))
                            .json();
            assertEquals("done", done.get("mode").asString());
            assertEquals(1, find(ui, "setup.finish").size());
            assertEquals(
                    AuditOutcome.OK, find(ui, "cluster.activate").get(0).outcome(), "activated");

            // Out of setup: an admin, the cluster active, calls over the session certificate.
            String path = "/api/clusters/" + id;
            assertEquals("active", expect(200, b.get(path)).json().get("state").asString());
            assertTrue(expect(200, b.get(path + "/me")).json().get("admin").asBoolean());
            expect(200, b.get("/api/admin/settings"));
            expect(201, b.post(path + "/topics", "{\"name\":\"orders.eu\"}"));
            expect(200, b.get(path + "/groups"));
            SessionCertificate current =
                    ui.bean(SessionCertificates.class)
                            .find(b.cookie("JSESSIONID"), id)
                            .orElseThrow();
            Instant end = current.certificate().getNotAfter().toInstant();
            Instant expected = Instant.now().plus(Duration.ofMinutes(30));
            assertTrue(
                    Duration.between(end, expected).abs().compareTo(Duration.ofMinutes(2)) < 0,
                    "the 30 minutes the step stored: " + end);
        }
    }

    /**
     * The operator's side: signs the waiting CSR with {@code rr_certgen intermediate} and the
     * test's client CA, running the command the UI gives.
     *
     * @return the chain file's text
     */
    private String sign(JsonNode waiting) throws Exception {
        Path operator = Files.createDirectories(temp.resolve("operator"));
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
        return Files.readString(operator.resolve(waiting.get("chainFile").asString()));
    }
}
