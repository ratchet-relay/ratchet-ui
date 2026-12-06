package com.ratchetrelay.ui.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.RunningUi;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The wizard, steps 1 to 4, against the whole application on SQLite: real HTTP, cookies, CSRF,
 * restarts.
 */
public class SetupFlowTest {

    @TempDir Path temp;

    @Test
    void beforeSetupOnlyTheSetupApiTheAppAndTheActuatorAnswer() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals(200, status.status());
            assertEquals("setup", status.json().get("mode").asString());
            assertEquals("PUBLIC_URL", status.json().get("next").asString());
            assertEquals(9, status.json().get("steps").size());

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
    void stepsTwoToFourInOrder() throws IOException {
        Path data = temp.resolve("data");

        try (RunningUi ui = RunningUi.start(data)) {
            ui.openSetupSession();
            assertEquals(
                    409,
                    ui.put("/api/setup/database", "{\"kind\":\"sqlite\"}").status(),
                    "URL first");
            assertEquals(
                    409,
                    ui.put("/api/setup/master-key", "{\"source\":\"file\"}").status(),
                    "database first");
            RunningUi.Reply bad =
                    ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com/ratchet\"}");
            assertEquals(400, bad.status());
            assertEquals("invalid", bad.json().get("reason").asString());

            RunningUi.Reply url =
                    ui.put("/api/setup/public-url", "{\"url\":\"https://UI.example.com:443/\"}");
            assertEquals("https://ui.example.com", url.json().get("url").asString());
            assertEquals("ui.example.com", url.json().get("relyingPartyId").asString());

            RunningUi.Reply probe = ui.post("/api/setup/database/test", "{\"kind\":\"sqlite\"}");
            assertTrue(probe.json().get("ok").asBoolean(), probe.body());
            assertEquals(400, ui.put("/api/setup/database", "{\"kind\":\"mysql\"}").status());
            RunningUi.Reply db = ui.put("/api/setup/database", "{\"kind\":\"sqlite\"}");
            assertEquals("done", db.step("DATABASE"));
            assertEquals(
                    409, ui.put("/api/setup/database", "{\"kind\":\"sqlite\"}").status(), "done");
            assertEquals(
                    409,
                    ui.put("/api/setup/public-url", "{\"url\":\"https://other.example.com\"}")
                            .status(),
                    "the URL is fixed once the database is chosen");

            assertEquals(
                    400,
                    ui.put("/api/setup/master-key", "{\"source\":\"environment\"}").status(),
                    "no variable");
            RunningUi.Reply key = ui.put("/api/setup/master-key", "{\"source\":\"file\"}");
            assertEquals("done", key.step("MASTER_KEY"));
            assertEquals("LOGIN_METHODS", key.json().get("next").asString());
            assertEquals(409, ui.put("/api/setup/master-key", "{\"source\":\"file\"}").status());
        }

        assertEquals("rw-------", mode(data.resolve("ratchet-ui.properties")));
        assertEquals("rw-------", mode(data.resolve("master.key")));
        assertEquals("rw-------", mode(data.resolve("ratchet-ui.db")));
        Properties bootstrap = new Properties();
        bootstrap.load(
                Files.newBufferedReader(
                        data.resolve("ratchet-ui.properties"), StandardCharsets.ISO_8859_1));
        assertEquals("https://ui.example.com", bootstrap.getProperty("ratchet.ui.public-url"));
        assertEquals("sqlite", bootstrap.getProperty("ratchet.ui.db.kind"));
        assertEquals("file", bootstrap.getProperty("ratchet.ui.master-key.source"));
    }

    @Test
    void aRestartKeepsTheStepsAndPrintsANewToken() {
        Path data = temp.resolve("data");
        String first;

        try (RunningUi ui = RunningUi.start(data)) {
            first = ui.token();
            ui.openSetupSession();
            ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}");
            ui.put("/api/setup/database", "{\"kind\":\"sqlite\"}");
            ui.put("/api/setup/master-key", "{\"source\":\"file\"}");
        }

        try (RunningUi ui = RunningUi.start(data)) {
            assertNotEquals(first, ui.token());
            assertEquals(
                    401,
                    ui.post("/api/setup/session", "{\"token\":\"" + first + "\"}").status(),
                    "old token void");
            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals("done", status.step("PUBLIC_URL"));
            assertEquals("done", status.step("DATABASE"));
            assertEquals("done", status.step("MASTER_KEY"));
        }
    }

    @Test
    void aRestartBeforeTheDatabaseForgetsThePublicUrl() {
        Path data = temp.resolve("data");

        try (RunningUi ui = RunningUi.start(data)) {
            ui.openSetupSession();
            ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}");
            assertEquals("done", ui.get("/api/setup").step("PUBLIC_URL"));
        }

        try (RunningUi ui = RunningUi.start(data)) {
            assertEquals("todo", ui.get("/api/setup").step("PUBLIC_URL"));
        }
    }

    @Test
    void aWrongMasterKeyStopsTheStart() throws IOException {
        Path data = temp.resolve("data");

        try (RunningUi ui = RunningUi.start(data)) {
            ui.openSetupSession();
            ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}");
            ui.put("/api/setup/database", "{\"kind\":\"sqlite\"}");
            ui.put("/api/setup/master-key", "{\"source\":\"file\"}");
        }

        byte[] other = new byte[32];
        new SecureRandom().nextBytes(other);
        Files.writeString(data.resolve("master.key"), Base64.getEncoder().encodeToString(other));
        Throwable e = assertThrows(Throwable.class, () -> RunningUi.start(data).close());
        assertTrue(chain(e).contains("is not the one this install was set up with"), chain(e));

        Files.delete(data.resolve("master.key"));
        e = assertThrows(Throwable.class, () -> RunningUi.start(data).close());
        assertTrue(chain(e).contains("is missing"), chain(e));
    }

    @Test
    void presetsApplyThemselvesAndCannotBeChanged() {
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        Map<String, String> presets =
                Map.of(
                        "ratchet.ui.public-url", "https://ui.example.com",
                        "ratchet.ui.db.kind", "sqlite",
                        "ratchet.ui.master-key", key);
        Path data = temp.resolve("data");

        try (RunningUi ui = RunningUi.start(data, presets)) {
            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals("preset", status.step("PUBLIC_URL"));
            assertEquals("preset", status.step("DATABASE"));
            assertEquals("preset", status.step("MASTER_KEY"));
            assertEquals("LOGIN_METHODS", status.json().get("next").asString());
            ui.openSetupSession();
            assertEquals(
                    "preset",
                    ui.put("/api/setup/public-url", "{\"url\":\"https://x.example.com\"}")
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(409, ui.put("/api/setup/master-key", "{\"source\":\"file\"}").status());
        }

        assertFalse(Files.exists(data.resolve("master.key")));

        // The key check was written with the preset key: the same key starts again.
        try (RunningUi ui = RunningUi.start(data, presets)) {
            assertEquals("preset", ui.get("/api/setup").step("MASTER_KEY"));
        }
    }

    private static String mode(Path file) throws IOException {
        return PosixFilePermissions.toString(Files.getPosixFilePermissions(file));
    }

    private static String chain(Throwable e) {
        StringBuilder out = new StringBuilder();

        for (Throwable t = e; t != null; t = t.getCause()) {
            out.append(t.getMessage()).append(" | ");
        }

        return out.toString();
    }
}
