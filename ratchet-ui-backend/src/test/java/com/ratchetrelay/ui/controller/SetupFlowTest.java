package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestPostgres;
import com.ratchetrelay.ui.crypto.MasterKey;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.service.AuditService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The wizard, steps 1 to 4, and the start's checks of the database and the master key, against the
 * whole application: real HTTP, cookies, CSRF, restarts.
 */
public class SetupFlowTest {

    @TempDir Path temp;

    @Test
    void beforeSetupOnlyTheSetupApiTheAppAndTheActuatorAnswer() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals(200, status.status());
            assertEquals("setup", status.json().get("mode").asString());
            assertEquals("token", status.json().get("next").asString(), "no setup session");
            assertEquals(11, status.json().get("steps").size());
            assertEquals("token", status.json().get("steps").get(0).get("id").asString());
            assertEquals(1, status.json().get("steps").get(0).get("position").asInt());

            RunningUi.Reply other = ui.get("/api/clusters");
            assertEquals(503, other.status());
            assertTrue(
                    other.contentType().startsWith("application/problem+json"),
                    other.contentType());

            RunningUi.Reply page = ui.get("/");
            assertEquals(200, page.status());
            assertTrue(page.body().contains("Ratchet UI"), page.body());

            assertEquals("UP", ui.management("/actuator/health").json().get("status").asString());
            assertFalse(
                    ui.management("/actuator/health").body().contains("components"), "no details");
            assertEquals(
                    "ratchet-ui-backend",
                    ui.management("/actuator/info").json().get("build").get("artifact").asString());
            assertEquals(200, ui.management("/actuator/metrics").status());
            assertEquals(404, ui.get("/actuator/health").status(), "no actuator on the main port");
        }
    }

    @Test
    void theTokenOpensASetupSession() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            String body = "{\"token\":\"" + ui.token() + "\"}";
            assertEquals(
                    403,
                    ui.postWithoutCsrf("/api/setup/session", body).status(),
                    "CSRF header needed");
            assertEquals(
                    401,
                    ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}")
                            .status());
            assertEquals(401, ui.post("/api/setup/session", "{\"token\":\"WRONG\"}").status());
            assertEquals(204, ui.post("/api/setup/session", body).status());
            assertEquals(
                    200,
                    ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}")
                            .status());
            assertEquals(
                    401,
                    ui.freshClient()
                            .put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}")
                            .status(),
                    "another browser has no session");
        }
    }

    @Test
    void fiveWrongTokensAMinuteStopAClient() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            for (int i = 0; i < 5; i++) {
                assertEquals(401, ui.post("/api/setup/session", "{\"token\":\"WRONG\"}").status());
            }

            assertEquals(
                    429,
                    ui.post("/api/setup/session", "{\"token\":\"" + ui.token() + "\"}").status());
        }
    }

    @Test
    void stepsTwoToFourInOrder() throws SQLException {
        Path data = temp.resolve("data");

        try (RunningUi ui = RunningUi.start(data)) {
            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals("done", status.step("database"), "the database is there from the start");
            assertEquals("todo", status.step("master-key"));
            ui.openSetupSession();
            assertEquals(
                    409,
                    ui.put("/api/setup/master-key", "{\"keyStored\":true}").status(),
                    "URL first");
            RunningUi.Reply bad =
                    ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com/ratchet\"}");
            assertEquals(400, bad.status());
            assertEquals("invalid", bad.json().get("reason").asString());

            RunningUi.Reply url =
                    ui.put("/api/setup/public-url", "{\"url\":\"https://UI.example.com:443/\"}");
            assertEquals("https://ui.example.com", url.json().get("url").asString());
            assertEquals("ui.example.com", url.json().get("relyingPartyId").asString());
            expect(200, ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}"));

            JsonNode db = expect(200, ui.get("/api/setup/database")).json();
            assertEquals("PostgreSQL", db.get("product").asString());
            assertEquals(TestPostgres.username(), db.get("user").asString());
            assertTrue(db.get("database").asString().startsWith("ratchet_ui_test_"), db.toString());

            JsonNode key = expect(200, ui.get("/api/setup/master-key")).json();
            String keyId = key.get("keyId").asString();
            assertEquals(
                    MasterKey.fromBase64(RunningUi.installation(data).masterKey()).id(), keyId);
            assertEquals("the variable RATCHET_UI_MASTER_KEY", key.get("source").asString());
            assertFalse(key.get("keyStored").asBoolean());
            assertTrue(
                    key.get("warning").asString().contains("nothing can recover it"),
                    key.toString());
            assertEquals(
                    400, ui.put("/api/setup/master-key", "{}").status(), "the copy not confirmed");
            assertEquals(400, ui.put("/api/setup/master-key", "{\"keyStored\":false}").status());
            assertEquals("todo", ui.get("/api/setup").step("master-key"));

            RunningUi.Reply done = ui.put("/api/setup/master-key", "{\"keyStored\":true}");
            assertEquals("done", done.step("master-key"));
            assertEquals("authentication", done.json().get("next").asString());
            assertTrue(ui.get("/api/setup/master-key").json().get("keyStored").asBoolean());
            assertEquals(409, ui.put("/api/setup/master-key", "{\"keyStored\":true}").status());
            assertEquals(
                    409,
                    ui.put("/api/setup/public-url", "{\"url\":\"https://other.example.com\"}")
                            .status(),
                    "the URL is fixed once the key is bound");
            List<AuditEvent> bound =
                    ui.bean(AuditService.class)
                            .find(AuditQuery.builder().action("setup.master-key").build());
            assertEquals(1, bound.size());
            assertEquals(keyId, bound.get(0).details().get("key-id"));
            String log = ui.logText();
            assertTrue(log.contains("is bound to this install at setup step 4"), "the warning");
            assertFalse(log.contains(RunningUi.installation(data).masterKey()), "never the key");
        }

        assertEquals(
                List.of(
                        "app_user",
                        "audit_event",
                        "auth_provider",
                        "cluster",
                        "cluster_address_map",
                        "cluster_issuer",
                        "cluster_node",
                        "email_token",
                        "flyway_schema_history",
                        "install",
                        "local_credential",
                        "passkey",
                        "setting",
                        "unlock_passphrase",
                        "user_cert",
                        "user_login"),
                tables(RunningUi.installation(data).databaseUrl()));
    }

    @Test
    void aRestartKeepsTheStepsAndPrintsANewToken() {
        Path data = temp.resolve("data");
        String first;

        try (RunningUi ui = RunningUi.start(data)) {
            first = ui.token();
            ui.setupThroughMasterKey();
        }

        try (RunningUi ui = RunningUi.start(data)) {
            assertNotEquals(first, ui.token());
            assertEquals(
                    401,
                    ui.post("/api/setup/session", "{\"token\":\"" + first + "\"}").status(),
                    "old token void");
            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals("done", status.step("public-url"));
            assertEquals("done", status.step("database"));
            assertEquals("done", status.step("master-key"));
            assertFalse(ui.logText().contains("is bound to this install at setup step 4"));
        }
    }

    @Test
    void aRestartKeepsThePublicUrlAndAKeyNotBoundYetCanChange() {
        Path data = temp.resolve("data");

        try (RunningUi ui = RunningUi.start(data)) {
            ui.openSetupSession();
            ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}");
        }

        String other = MasterKey.generate(new SecureRandom()).toBase64();

        try (RunningUi ui = RunningUi.start(data, Map.of("ratchet.ui.master-key", other))) {
            assertEquals("done", ui.get("/api/setup").step("public-url"));
            assertEquals("todo", ui.get("/api/setup").step("master-key"));
            ui.openSetupSession();
            assertEquals(
                    MasterKey.fromBase64(other).id(),
                    ui.get("/api/setup/master-key").json().get("keyId").asString());
        }
    }

    @Test
    void aWrongOrMissingMasterKeyStopsTheStart() {
        Path data = temp.resolve("data");

        try (RunningUi ui = RunningUi.start(data)) {
            ui.setupThroughMasterKey();
        }

        String other = MasterKey.generate(new SecureRandom()).toBase64();
        Throwable e =
                assertThrows(
                        Throwable.class,
                        () ->
                                RunningUi.start(data, Map.of("ratchet.ui.master-key", other))
                                        .close());
        assertTrue(chain(e).contains("is not the one this install was set up with"), chain(e));
        assertFalse(chain(e).contains(other), "never the key");

        e =
                assertThrows(
                        Throwable.class,
                        () -> RunningUi.start(data, Map.of("ratchet.ui.master-key", "")).close());
        assertTrue(
                chain(e).contains("RATCHET_UI_MASTER_KEY (or ratchet.ui.master-key) is not set"),
                chain(e));

        e =
                assertThrows(
                        Throwable.class,
                        () ->
                                RunningUi.start(data, Map.of("ratchet.ui.master-key", "not-a-key"))
                                        .close());
        assertTrue(
                chain(e).contains("RATCHET_UI_MASTER_KEY: the master key is not valid base64"),
                chain(e));
    }

    @Test
    void theMasterKeyFromAFileWhosePermissionsAreChecked() throws IOException {
        Path data = temp.resolve("data");
        String key = RunningUi.installation(data).masterKey();
        Path file = temp.resolve("secrets/master key");
        Files.createDirectories(file.getParent());
        Files.writeString(file, key + "\n");
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));
        Map<String, String> byFile = Map.of("ratchet.ui.master-key", "file:" + file);

        Throwable e = assertThrows(Throwable.class, () -> RunningUi.start(data, byFile).close());
        assertTrue(chain(e).contains("is rw-r--r--: others must have no permission"), chain(e));
        assertTrue(chain(e).contains("defaultMode 0440 with the pod's fsGroup"), chain(e));

        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("r--r-----"));

        try (RunningUi ui = RunningUi.start(data, byFile)) {
            ui.setupThroughMasterKey();
            assertEquals(
                    "the file " + file,
                    ui.get("/api/setup/master-key").json().get("source").asString());
        }

        // The same key given directly opens the install: the form does not matter.
        try (RunningUi ui = RunningUi.start(data)) {
            assertEquals("done", ui.get("/api/setup").step("master-key"));
        }

        e =
                assertThrows(
                        Throwable.class,
                        () ->
                                RunningUi.start(
                                                data,
                                                Map.of("ratchet.ui.master-key", "file:secrets/key"))
                                        .close());
        assertTrue(chain(e).contains("the file path must be absolute"), chain(e));
    }

    @Test
    void noDatabaseStopsTheStart() {
        Throwable e =
                assertThrows(
                        Throwable.class,
                        () ->
                                RunningUi.start(
                                                temp.resolve("data"),
                                                Map.of("ratchet.ui.db.url", ""))
                                        .close());
        assertTrue(chain(e).contains("Cannot start: RATCHET_UI_DB_URL is not set"), chain(e));

        e =
                assertThrows(
                        Throwable.class,
                        () ->
                                RunningUi.start(
                                                temp.resolve("data"),
                                                Map.of(
                                                        "ratchet.ui.db.url",
                                                        "jdbc:mysql://localhost/x"))
                                        .close());
        assertTrue(chain(e).contains("a PostgreSQL URL starts with jdbc:postgresql://"), chain(e));

        String missing =
                RunningUi.installation(temp.resolve("data"))
                        .databaseUrl()
                        .replaceAll("/[^/]*$", "/no_such_database");
        e =
                assertThrows(
                        Throwable.class,
                        () ->
                                RunningUi.start(
                                                temp.resolve("data"),
                                                Map.of("ratchet.ui.db.url", missing))
                                        .close());
        assertTrue(chain(e).contains("cannot connect to DatabaseConfig{url=" + missing), chain(e));
        assertTrue(chain(e).contains("no_such_database"), chain(e));
    }

    @Test
    void aPresetPublicUrlCannotBeChanged() {
        Map<String, String> presets = Map.of("ratchet.ui.public-url", "https://ui.example.com");

        try (RunningUi ui = RunningUi.start(temp.resolve("data"), presets)) {
            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals("preset", status.step("public-url"));
            assertEquals("done", status.step("database"));
            assertEquals("todo", status.step("master-key"));
            assertEquals("token", status.json().get("next").asString());
            ui.openSetupSession();
            assertEquals("master-key", ui.get("/api/setup").json().get("next").asString());
            assertEquals(
                    "preset",
                    ui.put("/api/setup/public-url", "{\"url\":\"https://x.example.com\"}")
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(
                    "done",
                    ui.put("/api/setup/master-key", "{\"keyStored\":true}").step("master-key"));
        }
    }

    private static List<String> tables(String url) throws SQLException {
        List<String> out = new ArrayList<>();

        try (Connection c =
                        DriverManager.getConnection(
                                url, TestPostgres.username(), TestPostgres.password());
                Statement s = c.createStatement();
                ResultSet rs =
                        s.executeQuery(
                                "SELECT tablename FROM pg_tables WHERE schemaname = 'public' "
                                        + "ORDER BY tablename")) {
            while (rs.next()) {
                out.add(rs.getString(1));
            }
        }

        return out;
    }

    private static String chain(Throwable e) {
        StringBuilder out = new StringBuilder();

        for (Throwable t = e; t != null; t = t.getCause()) {
            out.append(t.getMessage()).append(" | ");
        }

        return out.toString();
    }
}
