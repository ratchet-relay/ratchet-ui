package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.ClusterFixture.issuedBody;
import static com.ratchetrelay.ui.RunningUi.expect;
import static com.ratchetrelay.ui.controller.IssuerApiTest.chain;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.model.issuer.IssuerState;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.service.impl.CertificateUploadServiceImpl;
import com.ratchetrelay.ui.support.Pem;
import com.ratchetrelay.ui.support.SpiffeIds;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PublicKey;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The issuer store against the server's own tool (u5.md section 10): the UI's CSR, signed by the
 * real {@code rr_certgen intermediate} with the command the UI gives (and the test's client CA from
 * {@link LocalRrd}), is taken as uploaded and stored. No connection yet (U5b). Skipped, with a
 * message, when {@code rrd} is not built or {@code rr_certgen} has no {@code intermediate} command
 * (older than server {@code 8f60c54}).
 */
public class IssuerIT {

    @TempDir Path temp;

    private LocalRrd rrd;
    private String certgen;

    @BeforeEach
    void startServer() throws Exception {
        Assumptions.assumeTrue(
                LocalRrd.isAvailable(),
                "rrd and rr_certgen are not built: set -Dratchet.server to a "
                        + "built server repository (IssuerIT skipped)");
        certgen = certgen();
        Assumptions.assumeTrue(
                run(List.of(certgen, "--help"), temp).contains("intermediate --csr"),
                "rr_certgen has no intermediate command (older than server 8f60c54): IssuerIT"
                        + " skipped");
        rrd = LocalRrd.start();
    }

    @AfterEach
    void stopServer() throws Exception {
        if (rrd != null) {
            rrd.close();
        }
    }

    @Test
    void theToolSignsTheCsrAndTheChainIsTaken() throws Exception {
        String domain = SpiffeIds.trustDomain(LocalRrd.CLIENT_ID);

        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            JsonNode created =
                    expect(
                                    201,
                                    ui.post(
                                            "/api/clusters",
                                            issuedBody(
                                                    "prod",
                                                    List.of(rrd.address().toString()),
                                                    ClusterFixture.read(
                                                            rrd, "client/server-ca.crt"),
                                                    domain)))
                            .json();
            long id = created.get("cluster").get("id").asLong();
            JsonNode waiting = created.get("issuer").get("waiting");
            PublicKey key = TestIssuerChains.csrKey(waiting.get("csr").asString());

            // The operator's side: save the CSR, run the command given, on a node's config.
            Path operator = Files.createDirectories(temp.resolve("operator"));
            Files.writeString(
                    operator.resolve(waiting.get("csrFile").asString()),
                    waiting.get("csr").asString());
            Path conf = operator.resolve("rr.conf");
            Files.writeString(
                    conf, "[server]\npeer_tls_ca = " + rrd.file("tls/nodes-ca.pem") + "\n");
            List<String> command =
                    new ArrayList<>(Arrays.asList(waiting.get("command").asString().split(" ")));
            assertEquals("rr_certgen", command.get(0));
            assertTrue(command.contains("--domain=" + domain), command.toString());
            command.set(0, certgen);
            command.addAll(
                    List.of(
                            "--ca-cert=" + rrd.file("tls/clients-ca.pem"),
                            "--ca-key=" + rrd.file("ca/clients-ca.key"),
                            "--config=" + conf,
                            "--days=1",
                            "--out-dir=" + operator));
            run(command, operator);
            String name = waiting.get("chainFile").asString();
            Path chainFile = operator.resolve(name);
            assertTrue(Files.exists(chainFile), "the tool wrote " + name);

            // NAME.crt alone is refused with a pointer to the chain.
            JsonNode single =
                    ClusterReadApiTest.reason(
                            400,
                            "issuer-invalid",
                            ui.put(
                                    "/api/clusters/" + id + "/issuer",
                                    chain(
                                            Files.readString(
                                                    operator.resolve("ratchet-ui-prod.crt")))));
            assertTrue(single.get("detail").asString().contains("NAME-chain.pem"));

            JsonNode taken =
                    expect(
                                    200,
                                    ui.put(
                                            "/api/clusters/" + id + "/issuer",
                                            chain(Files.readString(chainFile))))
                            .json();
            JsonNode active = taken.get("active");
            X509Certificate clientCa =
                    Pem.certificates(Files.readString(rrd.file("tls/clients-ca.pem")), "ca").get(0);
            assertEquals(domain, active.get("nameConstraint").asString());
            assertEquals("CN=ratchet-ui-prod", active.get("subject").asString());
            assertEquals(
                    CertificateUploadServiceImpl.fingerprint(clientCa),
                    active.get("anchor").get("fingerprintSha256").asString());
            // LocalRrd's client CA lasts two days, so the intermediate ends within the banner days.
            assertEquals(1, taken.get("warnings").size(), taken.toString());
            assertTrue(taken.get("warnings").get(0).asString().contains("ends in 0 days"));

            Issuer stored =
                    ui.bean(IssuerRepository.class).find(id, IssuerState.ACTIVE).orElseThrow();
            X509Certificate intermediate =
                    Pem.certificates(stored.certificate().orElseThrow(), "stored").get(0);
            assertEquals(key, intermediate.getPublicKey(), "signed for the UI's key");
            assertEquals(0, intermediate.getBasicConstraints(), "pathlen 0");
            assertEquals(
                    List.of(clientCa),
                    Pem.certificates(stored.chain().orElseThrow(), "stored chain"),
                    "the anchor is the cluster's client CA");
        }
    }

    /** The {@code rr_certgen} that {@link LocalRrd} uses. */
    private static String certgen() {
        String path = System.getProperty("ratchet.certgen", "");

        if (path.isEmpty()) {
            path =
                    Path.of(System.getProperty("ratchet.server", ""), "build/tools/rr_certgen")
                            .toString();
        }

        return new File(path).getAbsolutePath();
    }

    private static String run(List<String> command, Path dir)
            throws IOException, InterruptedException {
        Process p =
                new ProcessBuilder(command)
                        .directory(dir.toFile())
                        .redirectErrorStream(true)
                        .start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        if (!p.waitFor(30, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            throw new IllegalStateException(command + " did not finish");
        }

        if (p.exitValue() != 0 && !command.contains("--help")) {
            throw new IllegalStateException(command + " failed: " + out);
        }

        return out;
    }
}
