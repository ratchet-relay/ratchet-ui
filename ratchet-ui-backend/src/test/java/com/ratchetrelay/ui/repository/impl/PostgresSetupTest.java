package com.ratchetrelay.ui.repository.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestMail;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.EmailTokenRepository;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditRetentionService;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The database step on PostgreSQL. Runs an embedded PostgreSQL (real binaries, no Docker), or the
 * server named by {@code -Dratchet.ui.test.postgres.url=jdbc:postgresql://host:port/postgres} with
 * {@code .username} and {@code .password}; that user must be able to create databases. Each test
 * gets a database of its own.
 */
public class PostgresSetupTest {

    private static final AtomicInteger DATABASES = new AtomicInteger();

    private static EmbeddedPostgres embedded;
    private static String adminUrl;
    private static String username;
    private static String password;

    @TempDir Path temp;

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

            RunningUi.Reply bad =
                    ui.post(
                            "/api/setup/database/test",
                            body(url.replace("/" + database(url), "/no_such_database"), password));
            assertFalse(bad.json().get("ok").asBoolean(), bad.body());
            assertTrue(
                    bad.json().get("problem").asString().contains("no_such_database"), bad.body());

            assertEquals(
                    400,
                    ui.post(
                                    "/api/setup/database/test",
                                    "{\"kind\":\"postgresql\",\"url\":\"jdbc:mysql://x/y\",\"username\":\"u\"}")
                            .status());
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
            assertEquals(
                    "done",
                    ui.put("/api/setup/master-key", "{\"source\":\"file\"}").step("MASTER_KEY"));

            try (FakeOidcProvider idp = FakeOidcProvider.start()) {
                RunningUi.expect(
                        201,
                        ui.post(
                                "/api/setup/login-methods",
                                "{\"kind\":\"oidc\",\"name\":\"Corp\","
                                        + "\"issuer\":\""
                                        + idp.issuer()
                                        + "\",\"clientId\":\"ui\",\"clientSecret\":\"s3cret-value\"}"));
                RunningUi.expect(
                        200,
                        ui.put(
                                "/api/setup/login-methods/corp",
                                "{\"clientSecret\":\"other-s3cret\",\"verifiesEmail\":true}"));
            }

            RunningUi.expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}"));
            RunningUi.expect(
                    200,
                    ui.put(
                            "/api/setup/registration",
                            "{\"mode\":\"approval\",\"allowedDomains\":[\"example.com\"]}"));
            RunningUi.expect(200, ui.put("/api/setup/registration", "{\"mode\":\"open\"}"));
            RunningUi.expect(200, ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":true}"));
            assertEquals(
                    "other-s3cret",
                    ui.bean(LoginMethodService.class).clientSecret("corp").orElseThrow());
            List<AuditEvent> events =
                    ui.bean(AuditService.class).find(AuditQuery.builder().limit(3).build());
            assertEquals("settings.recovery", events.get(0).action());
            assertEquals(
                    2,
                    ui.bean(AuditService.class)
                            .find(AuditQuery.builder().action("settings.registration").build())
                            .size());
            assertEquals(
                    1,
                    ui.bean(AuditService.class)
                            .find(
                                    AuditQuery.builder()
                                            .action("setup.session")
                                            .outcome(AuditOutcome.OK)
                                            .build())
                            .size());
        }

        assertEquals(
                List.of(
                        "app_user",
                        "audit_event",
                        "auth_provider",
                        "cluster",
                        "cluster_address_map",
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
                tables(url));

        try (RunningUi ui = RunningUi.start(data)) {
            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals("done", status.step("DATABASE"));
            assertEquals("done", status.step("MASTER_KEY"));
            assertEquals("done", status.step("LOGIN_METHODS"));
            assertEquals("done", status.step("REGISTRATION"));
            assertEquals("done", status.step("RECOVERY"));
            ui.openSetupSession();
            assertEquals(
                    "[\"example.com\"]",
                    ui.get("/api/setup/registration").json().get("allowedDomains").toString());
            assertTrue(
                    ui.get("/api/setup/login-methods")
                            .json()
                            .get(0)
                            .get("verifiesEmail")
                            .asBoolean());
        }
    }

    @Test
    void theUserTablesKeepTheirRules() throws SQLException {
        String url = newDatabase();

        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            ui.openSetupSession();
            ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}");
            RunningUi.expect(200, ui.put("/api/setup/database", body(url, password)));
            UserStorageChecks.run(ui.bean(UserRepository.class));
            EmailTokenChecks.run(
                    ui.bean(UserRepository.class), ui.bean(EmailTokenRepository.class));
            UnlockStorageChecks.run(
                    ui.bean(UserRepository.class), ui.bean(UnlockMethodRepository.class));
            ClusterStorageChecks.run(
                    ui.bean(UserRepository.class),
                    ui.bean(ClusterRepository.class),
                    ui.bean(UserCertRepository.class),
                    ui.bean(AuditService.class));
        }
    }

    @Test
    void signInsOnPostgresql() throws SQLException {
        String url = newDatabase();

        try (FakeOidcProvider idp = FakeOidcProvider.start();
                RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            idp.client("ratchet-ui", "s3cret-value");
            ui.openSetupSession();
            RunningUi.expect(
                    200, ui.put("/api/setup/public-url", "{\"url\":\"" + ui.baseUrl() + "\"}"));
            RunningUi.expect(200, ui.put("/api/setup/database", body(url, password)));
            RunningUi.expect(200, ui.put("/api/setup/master-key", "{\"source\":\"file\"}"));
            RunningUi.expect(
                    201,
                    ui.post(
                            "/api/setup/login-methods",
                            "{\"kind\":\"oidc\",\"slug\":\"corp\","
                                    + "\"issuer\":\""
                                    + idp.issuer()
                                    + "\",\"clientId\":\"ratchet-ui\",\"clientSecret\":\"s3cret-value\"}"));
            RunningUi.expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}"));
            RunningUi.expect(200, ui.put("/api/setup/registration", "{\"mode\":\"approval\"}"));
            RunningUi.expect(
                    200, ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":false}"));
            RunningUi.expect(200, ui.put("/api/setup/smtp", "{\"enabled\":false}"));
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));
            RunningUi.expect(
                    204,
                    ui.put(
                            "/api/session/passphrase",
                            "{\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}"));
            assertEquals("done", ui.get("/api/setup").step("FIRST_ACCOUNT"));
            assertEquals("active", ui.get("/api/session").json().get("state").asString());
            ui.bean(Database.class)
                    .jdbc()
                    .sql("UPDATE install SET state = 'DONE' WHERE id = 1")
                    .update();

            RunningUi.Browser other = ui.freshClient();
            RunningUi.expect(
                    201,
                    other.post(
                            "/api/auth/register",
                            "{\"userName\":\"Grace\",\"password\":\"a long password here\"}"));
            RunningUi.expect(204, other.post("/api/session/logout", ""));
            assertEquals(
                    401,
                    other.post(
                                    "/api/auth/login",
                                    "{\"userName\":\"grace\",\"password\":\"nope-nope-nope\"}")
                            .status());
            assertEquals(
                    "pending",
                    RunningUi.expect(
                                    200,
                                    other.post(
                                            "/api/auth/login",
                                            "{\"userName\":\"GRACE\",\"password\":\"a long password here\"}"))
                            .json()
                            .get("state")
                            .asString());

            idp.nextUser(FakeOidcProvider.User.of("root-2", "ROOT@example.com", true));
            RunningUi.Browser linked = ui.freshClient();
            assertEquals("/", linked.signIn("corp"));
            assertEquals(
                    ui.get("/api/session").json().get("id").asLong(),
                    linked.get("/api/session").json().get("id").asLong(),
                    "linked by the verified e-mail");
            assertEquals(
                    1,
                    ui.bean(AuditService.class)
                            .find(AuditQuery.builder().action("user.login-linked").build())
                            .size());
        }
    }

    @Test
    void adminAndAuditOnPostgresql() throws SQLException {
        String url = newDatabase();

        try (FakeOidcProvider idp = FakeOidcProvider.start();
                RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            idp.client("ratchet-ui", "s3cret-value");
            ui.openSetupSession();
            RunningUi.expect(
                    200, ui.put("/api/setup/public-url", "{\"url\":\"" + ui.baseUrl() + "\"}"));
            RunningUi.expect(200, ui.put("/api/setup/database", body(url, password)));
            RunningUi.expect(200, ui.put("/api/setup/master-key", "{\"source\":\"file\"}"));
            RunningUi.expect(
                    201,
                    ui.post(
                            "/api/setup/login-methods",
                            "{\"kind\":\"oidc\",\"slug\":\"corp\","
                                    + "\"issuer\":\""
                                    + idp.issuer()
                                    + "\",\"clientId\":\"ratchet-ui\",\"clientSecret\":\"s3cret-value\"}"));
            RunningUi.expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}"));
            RunningUi.expect(200, ui.put("/api/setup/registration", "{\"mode\":\"approval\"}"));
            RunningUi.expect(
                    200, ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":false}"));
            RunningUi.expect(200, ui.put("/api/setup/smtp", "{\"enabled\":false}"));
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));
            ui.bean(Database.class)
                    .jdbc()
                    .sql("UPDATE install SET state = 'DONE' WHERE id = 1")
                    .update();
            long root = ui.get("/api/session").json().get("id").asLong();
            ui.admins().grant(root);

            RunningUi.Browser grace = ui.freshClient();
            long graceId =
                    RunningUi.expect(
                                    201,
                                    grace.post(
                                            "/api/auth/register",
                                            "{\"userName\":\"grace\",\"password\":\"a long password here\"}"))
                            .json()
                            .get("id")
                            .asLong();
            RunningUi.Browser henry = ui.freshClient();
            long henryId =
                    RunningUi.expect(
                                    201,
                                    henry.post(
                                            "/api/auth/register",
                                            "{\"userName\":\"henry\",\"password\":\"a long password here\"}"))
                            .json()
                            .get("id")
                            .asLong();
            assertEquals(
                    2, RunningUi.expect(200, ui.get("/api/admin/registrations")).json().size());
            RunningUi.expect(200, ui.post("/api/admin/registrations/" + graceId + "/approve", ""));
            RunningUi.expect(204, ui.post("/api/admin/registrations/" + henryId + "/refuse", ""));
            assertTrue(
                    ui.bean(UserRepository.class).findCredential("henry").isEmpty(),
                    "gone with its user");
            RunningUi.expect(
                    204,
                    ui.put(
                            "/api/admin/users/" + graceId + "/password",
                            "{\"password\":\"another long one\"}"));
            assertTrue(grace.get("/api/session").json().get("mustChangePassword").asBoolean());
            RunningUi.expect(
                    204,
                    grace.put(
                            "/api/session/password",
                            "{\"currentPassword\":\"another long one\",\"newPassword\":\"my fresh new secret\"}"));
            assertEquals(
                    "disabled",
                    RunningUi.expect(200, ui.post("/api/admin/users/" + graceId + "/disable", ""))
                            .json()
                            .get("state")
                            .asString());
            assertEquals(2, ui.get("/api/admin/users").json().get("items").size());
            RunningUi.expect(200, ui.put("/api/admin/settings", "{\"auditRetentionDays\":30}"));

            JsonNode approvals =
                    RunningUi.expect(
                                    200,
                                    ui.get(
                                            "/api/admin/audit?action=user.&outcome=ok&user="
                                                    + root
                                                    + "&from=2000-01-01T00:00:00Z"))
                            .json()
                            .get("items");
            assertEquals("user.disable", approvals.get(0).get("action").asString());
            assertEquals(
                    5,
                    approvals.size(),
                    "register (root itself), approve, refuse, password-set, disable: " + approvals);
            assertEquals("User root", approvals.get(0).get("userName").asString());
            AuditService audit = ui.bean(AuditService.class);
            audit.record(
                    AuditEvent.builder("test.old", AuditOutcome.OK)
                            .at(Instant.now().minus(Duration.ofDays(31)))
                            .build());
            assertEquals(1, ui.bean(AuditRetentionService.class).deleteExpired());
            assertEquals(
                    "1",
                    audit.find(AuditQuery.builder().action("audit.retention").build())
                            .get(0)
                            .details()
                            .get("deleted"));
        }
    }

    @Test
    void mailAndPasswordResetOnPostgresql() throws SQLException {
        String url = newDatabase();
        String pw = "correct horse battery";

        try (TestMail mail = TestMail.start();
                RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            ui.openSetupSession();
            RunningUi.expect(
                    200, ui.put("/api/setup/public-url", "{\"url\":\"" + ui.baseUrl() + "\"}"));
            RunningUi.expect(200, ui.put("/api/setup/database", body(url, password)));
            RunningUi.expect(200, ui.put("/api/setup/master-key", "{\"source\":\"file\"}"));
            RunningUi.expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}"));
            RunningUi.expect(200, ui.put("/api/setup/registration", "{\"mode\":\"open\"}"));
            RunningUi.expect(
                    200, ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":false}"));
            RunningUi.expect(
                    202,
                    ui.put(
                            "/api/setup/smtp",
                            mail.settings("starttls", TestMail.PASSWORD, "admin@example.com")));
            RunningUi.expect(
                    200,
                    ui.post(
                            "/api/setup/smtp/confirm",
                            "{\"code\":\""
                                    + TestMail.code(mail.last(1, "admin@example.com"))
                                    + "\"}"));
            RunningUi.expect(
                    201,
                    ui.post(
                            "/api/setup/first-account",
                            "{\"userName\":\"root\",\"password\":\""
                                    + pw
                                    + "\",\"email\":\"root@example.com\"}"));
            RunningUi.expect(
                    204,
                    ui.freshClient()
                            .post(
                                    "/api/auth/email/confirm",
                                    "{\"token\":\""
                                            + TestMail.token(mail.last(2, "root@example.com"))
                                            + "\"}"));
            ui.bean(Database.class)
                    .jdbc()
                    .sql("UPDATE install SET state = 'DONE' WHERE id = 1")
                    .update();

            RunningUi.expect(
                    202,
                    ui.freshClient()
                            .post("/api/auth/password-reset", "{\"email\":\"root@example.com\"}"));
            String token = TestMail.token(mail.last(3, "root@example.com"));
            RunningUi.expect(
                    204,
                    ui.freshClient()
                            .post(
                                    "/api/auth/password-reset/confirm",
                                    "{\"token\":\""
                                            + token
                                            + "\",\"newPassword\":\"a brand new password\"}"));
            assertEquals(401, ui.get("/api/session").status(), "the reset ends every session");
            RunningUi.expect(
                    200,
                    ui.freshClient()
                            .post(
                                    "/api/auth/login",
                                    "{\"userName\":\"root\",\"password\":\"a brand new password\"}"));
            assertEquals(
                    "Your Ratchet UI password was reset",
                    TestMail.subject(mail.last(4, "root@example.com")));
        }
    }

    private static String body(String url, String pass) {
        return "{\"kind\":\"postgresql\",\"url\":\""
                + url
                + "\",\"username\":\""
                + username
                + "\",\"password\":\""
                + pass
                + "\"}";
    }

    private static String newDatabase() throws SQLException {
        String name =
                "ratchet_ui_test_"
                        + ProcessHandle.current().pid()
                        + "_"
                        + DATABASES.incrementAndGet();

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
}
