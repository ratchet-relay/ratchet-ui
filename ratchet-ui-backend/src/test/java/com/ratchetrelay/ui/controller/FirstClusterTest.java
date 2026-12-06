package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.repository.ClusterRepository;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Wizard step 10 without a server: its order, who may take it, and a locked session. The step done
 * against a server is in {@code FirstClusterIT}.
 */
public class FirstClusterTest {

    private static final TestCertificates.Made CERT =
            TestCertificates.ec("spiffe://example.org/user/root").signedByCa().make();
    private static final String BODY =
            ClusterFixture.clusterBody(
                    "prod",
                    List.of("127.0.0.1:1"),
                    TestCertificates.pem(List.of(CERT.chain().get(1))),
                    null,
                    CERT.certificatePem(),
                    CERT.keyPem());

    @TempDir Path temp;

    @Test
    void stepTenComesAfterAnAccountThatUnlocks() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            ui.setupThroughMasterKey(ui.baseUrl());
            assertEquals(
                    "todo",
                    expect(200, ui.get("/api/setup/first-cluster")).json().get("state").asString());
            RunningUi.Reply early = ui.post("/api/setup/first-cluster", BODY);
            assertEquals(409, early.status(), early.body());
            assertEquals("todo", ui.get("/api/setup").step("FIRST_CLUSTER"));
        }
    }

    @Test
    void stepTenNeedsTheSignedInFirstUserUnlocked() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            ClusterFixture.setUpThroughFirstAccount(ui);

            RunningUi.Browser tokenOnly = ui.freshClient();
            tokenOnly.openSetupSession();
            RunningUi.Reply anonymous = tokenOnly.post("/api/setup/first-cluster", BODY);
            assertEquals(409, anonymous.status(), anonymous.body());
            assertEquals("state", anonymous.json().get("reason").asString());

            expect(204, ui.post("/api/session/lock", ""));
            RunningUi.Reply locked = ui.post("/api/setup/first-cluster", BODY);
            assertEquals(423, locked.status(), locked.body());

            expect(
                    200,
                    ui.post(
                            "/api/session/unlock",
                            "{\"method\":\"passphrase\",\"passphrase\":\""
                                    + RunningUi.PASSPHRASE
                                    + "\"}"));
            RunningUi.Reply issued =
                    ui.post(
                            "/api/setup/first-cluster",
                            ClusterFixture.issuedBody(
                                    "prod",
                                    List.of("127.0.0.1:1"),
                                    TestCertificates.pem(List.of(CERT.chain().get(1))),
                                    "example.org"));
            assertEquals(400, issued.status(), "mode issued comes to step 10 with U5c");
            assertEquals("invalid", issued.json().get("reason").asString());

            RunningUi.Reply down = ui.post("/api/setup/first-cluster", BODY);
            assertEquals(502, down.status(), down.body());
            assertEquals("connection-failed", down.json().get("reason").asString());
            assertEquals(0, ui.bean(ClusterRepository.class).list().size(), "nothing saved");
            assertEquals("setup", ui.get("/api/setup").json().get("mode").asString());
        }
    }
}
