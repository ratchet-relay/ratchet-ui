package com.ratchetrelay.ui.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.RunningUi;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The database step on PostgreSQL. Runs an embedded PostgreSQL (real binaries, no Docker), or the server
 * named by {@code -Dratchet.ui.test.postgres.url=jdbc:postgresql://host:port/postgres} with
 * {@code .username} and {@code .password}; that user must be able to create databases. Each test gets
 * a database of its own.
 */
class PostgresSetupTest {

    private static final AtomicInteger DATABASES = new AtomicInteger();

    private static EmbeddedPostgres embedded;
    private static String adminUrl;
    private static String username;
    private static String password;

    @TempDir
    Path temp;

    @BeforeAll
    static void startServer() throws IOException {
        String external = System.getProperty("ratchet.ui.test.postgres.url");
        if (external != null && !external.isBlank()) {
            adminUrl = external;
            username = System.getProperty("ratchet.ui.test.postgres.username", "postgres");
            password = System.getProperty("ratchet.ui.test.postgres.password", "");
        } else {
            embedded = EmbeddedPostgres.builder().start();
            adminUrl = embedded.getJdbcUrl("postgres", "postgres");
            username = "postgres";
            password = "";
        }
    }

    @AfterAll
    static void stopServer() throws IOException {
        if (embedded != null) {
            embedded.close();
        }
    }

    @Test
    void theTestReportsTheServerAndRefusesABadLogin() throws SQLException {
        String url = newDatabase();
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            ui.openSetupSession();
            RunningUi.Reply ok = ui.post("/api/setup/database/test", body(url, password));
            assertTrue(ok.json().get("ok").asBoolean(), ok.body());
            assertEquals("PostgreSQL", ok.json().get("product").asString());

            RunningUi.Reply bad = ui.post("/api/setup/database/test",
                body(url.replace("/" + database(url), "/no_such_database"), password));
            assertFalse(bad.json().get("ok").asBoolean(), bad.body());
            assertTrue(bad.json().get("problem").asString().contains("no_such_database"), bad.body());

            assertEquals(400, ui.post("/api/setup/database/test",
                "{\"kind\":\"postgresql\",\"url\":\"jdbc:mysql://x/y\",\"username\":\"u\"}").status());
        }
    }

    @Test
    void theWizardRunsOnPostgresqlAndARestartFindsIt() throws SQLException {
        String url = newDatabase();
        Path data = temp.resolve("data");
        try (RunningUi ui = RunningUi.start(data)) {
            ui.openSetupSession();
            ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}");
            RunningUi.Reply db = ui.put("/api/setup/database", body(url, password));
            assertEquals("done", db.step("DATABASE"), db.body());
            assertEquals("done", ui.put("/api/setup/master-key", "{\"source\":\"file\"}").step("MASTER_KEY"));
        }
        assertEquals(List.of("flyway_schema_history", "install", "setting"), tables(url));
        try (RunningUi ui = RunningUi.start(data)) {
            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals("done", status.step("DATABASE"));
            assertEquals("done", status.step("MASTER_KEY"));
        }
    }

    private static String body(String url, String pass) {
        return "{\"kind\":\"postgresql\",\"url\":\"" + url + "\",\"username\":\"" + username + "\",\"password\":\""
            + pass + "\"}";
    }

    private static String newDatabase() throws SQLException {
        String name = "ratchet_ui_test_" + ProcessHandle.current().pid() + "_" + DATABASES.incrementAndGet();
        try (Connection c = DriverManager.getConnection(adminUrl, username, password);
             Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE " + name);
        }
        return adminUrl.substring(0, adminUrl.lastIndexOf('/') + 1) + name;
    }

    private static String database(String url) {
        return url.substring(url.lastIndexOf('/') + 1);
    }

    private static List<String> tables(String url) throws SQLException {
        List<String> out = new ArrayList<>();
        try (Connection c = DriverManager.getConnection(url, username, password);
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT tablename FROM pg_tables WHERE schemaname = 'public' "
                 + "ORDER BY tablename")) {
            while (rs.next()) {
                out.add(rs.getString(1));
            }
        }
        return out;
    }
}
