package com.ratchetrelay.ui.repository.impl;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * Wizard steps 9 and 10 on PostgreSQL (embedded) against a server ({@link LocalRrd}), then a
 * restart: the first user signs in again, unlocks (the recheck runs on PostgreSQL), and is an
 * admin. Skipped, with a message, when {@code rrd} is not built.
 */
public class PostgresFirstClusterIT {

    @TempDir Path temp;

    @Test
    void stepsNineAndTenOnPostgresql() throws Exception {
        Assumptions.assumeTrue(
                LocalRrd.isAvailable(),
                "rrd and rr_certgen are not built: set -Dratchet.server to a "
                        + "built server repository (PostgresFirstClusterIT skipped)");

        try (EmbeddedPostgres pg = EmbeddedPostgres.builder().start();
                LocalRrd rrd = LocalRrd.start()) {
            String adminUrl = pg.getJdbcUrl("postgres", "postgres");

            try (Connection c = DriverManager.getConnection(adminUrl, "postgres", "");
                    Statement s = c.createStatement()) {
                s.execute("CREATE DATABASE ratchet_ui_first_cluster");
            }

            String url =
                    adminUrl.substring(0, adminUrl.lastIndexOf('/') + 1)
                            + "ratchet_ui_first_cluster";
            Path data = temp.resolve("data");
            long clusterId;

            try (RunningUi ui = RunningUi.start(data)) {
                ClusterFixture.setUpThroughFirstAccount(
                        ui,
                        "{\"kind\":\"postgresql\",\"url\":\""
                                + url
                                + "\",\"username\":\"postgres\",\"password\":\"\"}");
                assertEquals("done", ui.get("/api/setup").step("FIRST_ACCOUNT"));
                ClusterFixture.grant(rrd, LocalRrd.CLIENT_ID, "*", AclAction.values());
                RunningUi.Reply done =
                        ui.post(
                                "/api/setup/first-cluster",
                                ClusterFixture.clusterBody(rrd, "prod", "client"));
                assertEquals(201, done.status(), done.body());
                assertEquals("done", done.json().get("mode").asString());
                assertTrue(expect(200, ui.get("/api/session")).json().get("admin").asBoolean());
                clusterId = expect(200, ui.get("/api/clusters")).json().get(0).get("id").asLong();
            }

            try (RunningUi ui = RunningUi.start(data)) {
                assertEquals("done", ui.get("/api/setup").json().get("mode").asString());
                expect(
                        200,
                        ui.post(
                                "/api/auth/login",
                                "{\"userName\":\"root\",\"password\":\""
                                        + ClusterFixture.PASSWORD
                                        + "\"}"));
                expect(
                        200,
                        ui.post(
                                "/api/session/unlock",
                                "{\"method\":\"passphrase\",\"passphrase\":\""
                                        + RunningUi.PASSPHRASE
                                        + "\"}"));
                expect(200, ui.get("/api/admin/settings"));
                JsonNode me = expect(200, ui.get("/api/clusters/" + clusterId + "/me")).json();
                assertTrue(me.get("admin").asBoolean());
            }
        }
    }
}
