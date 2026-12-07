package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeGitHub;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.SignInFixture;
import com.ratchetrelay.ui.TestMail;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * After setup: the lock-out guard on the admin routes, the verification setting under {@code
 * /api/admin/settings}, and the limited authority of local accounts without a confirmed address
 * (R5a), against the whole application.
 */
public class AdminLockoutTest {

    private static final String PASSWORD = "correct horse battery";

    @TempDir Path temp;

    private FakeOidcProvider idp;
    private FakeGitHub github;
    private TestMail mail;

    @BeforeEach
    void start() {
        idp = FakeOidcProvider.start();
        github = FakeGitHub.start();
        mail = TestMail.start();
    }

    @AfterEach
    void stop() {
        idp.close();
        github.close();
        mail.close();
    }

    @Test
    void anAdminCannotLockThemselfOut() {
        Map<String, String> properties = new HashMap<>(github.properties());
        properties.put("ratchet.ui.allowed-domains", "other.com");

        try (RunningUi ui = RunningUi.start(temp.resolve("data"), properties)) {
            // The wizard stores "any domain" over the property.
            SignInFixture.setupThroughMail(ui, idp, github, "open", List.of());
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));
            SignInFixture.finishSetup(ui);
            SignInFixture.makeAdmin(ui);

            assertEquals(
                    "locks-you-out",
                    reason(ui.put("/api/admin/domains", "{\"allowedDomains\":[\"other.com\"]}")));
            assertEquals(
                    "locks-you-out",
                    reason(ui.delete("/api/admin/domains")),
                    "a reset to the property's list");
            expect(200, ui.put("/api/admin/domains", "{\"allowedDomains\":[\"example.com\"]}"));

            assertEquals(
                    "locks-you-out",
                    reason(ui.put("/api/admin/providers/corp", "{\"enabled\":false}")));
            assertEquals("locks-you-out", reason(ui.delete("/api/admin/providers/corp")));
            expect(200, ui.put("/api/admin/providers/github", "{\"enabled\":false}"));
            expect(204, ui.delete("/api/admin/providers/github"));
            assertTrue(ui.get("/api/admin/providers").body().contains("\"corp\""), "corp is kept");
        }
    }

    @Test
    void theVerificationSettingAndTheLimitedAuthority() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "open", List.of());
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));
            SignInFixture.finishSetup(ui);
            SignInFixture.makeAdmin(ui);

            JsonNode s = expect(200, ui.get("/api/admin/settings")).json();
            assertFalse(s.get("localEmailVerification").asBoolean());
            assertEquals("built-in", s.get("sources").get("localEmailVerification").asString());
            assertFalse(s.get("defaults").get("localEmailVerification").asBoolean());
            assertEquals(
                    "not-available",
                    reason(ui.put("/api/admin/settings", "{\"localEmailVerification\":true}")),
                    "mail is off");

            expect(
                    202,
                    ui.put(
                            "/api/admin/smtp",
                            mail.settings("starttls", TestMail.PASSWORD, "admin@example.com")));
            expect(
                    200,
                    ui.post(
                            "/api/admin/smtp/confirm",
                            "{\"code\":\""
                                    + TestMail.code(mail.last(1, "admin@example.com"))
                                    + "\"}"));
            s =
                    expect(200, ui.put("/api/admin/settings", "{\"localEmailVerification\":true}"))
                            .json();
            assertTrue(s.get("localEmailVerification").asBoolean());
            assertEquals("admin", s.get("sources").get("localEmailVerification").asString());
            assertEquals(
                    "state",
                    reason(ui.put("/api/admin/smtp", "{\"enabled\":false}")),
                    "mail stays on while addresses are confirmed");

            // A local registration holds the limited authority until its link is used.
            RunningUi.Browser alice = ui.freshClient();
            expect(201, alice.post("/api/auth/register", account("alice", "alice@example.com")));
            assertEquals(200, alice.get("/api/session").status());
            assertEquals(403, alice.get("/api/session/passkeys").status());
            assertEquals(403, alice.get("/api/session/audit").status());
            expect(204, alice.post("/api/auth/email/confirm", token(2, "alice@example.com")));
            expect(200, alice.get("/api/session/passkeys"));

            // With approval: the address first (the link may be sent again), then the approval.
            expect(200, ui.put("/api/admin/settings", "{\"registrationMode\":\"approval\"}"));
            RunningUi.Browser bob = ui.freshClient();
            expect(201, bob.post("/api/auth/register", account("bob", "bob@example.com")));
            assertEquals("pending", bob.get("/api/session").json().get("state").asString());
            expect(
                    202,
                    bob.put(
                            "/api/session/email",
                            "{\"email\":\"bob@example.com\",\"currentPassword\":\""
                                    + PASSWORD
                                    + "\"}"));
            expect(204, bob.post("/api/auth/email/confirm", token(4, "bob@example.com")));
            assertEquals(
                    403,
                    bob.put(
                                    "/api/session/email",
                                    "{\"email\":\"bob@example.com\",\"currentPassword\":\""
                                            + PASSWORD
                                            + "\"}")
                            .status(),
                    "confirmed, bob now waits for approval like any pending user");

            // A reset brings the built-in default back.
            s =
                    expect(
                                    200,
                                    ui.put(
                                            "/api/admin/settings",
                                            "{\"reset\":[\"localEmailVerification\"]}"))
                            .json();
            assertFalse(s.get("localEmailVerification").asBoolean());
            assertEquals("built-in", s.get("sources").get("localEmailVerification").asString());
        }
    }

    @Test
    void anUnconfirmedLocalAdminCannotTurnTheVerificationOn() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughRecovery(ui, idp, github, "open", List.of());
            expect(201, ui.post("/api/setup/first-account", account("root", null)));
            expect(200, ui.put("/api/setup/smtp", "{\"enabled\":false}"));
            SignInFixture.finishSetup(ui);
            SignInFixture.makeAdmin(ui);

            assertEquals(
                    "locks-you-out",
                    reason(ui.put("/api/admin/settings", "{\"localEmailVerification\":true}")),
                    "checked before mail");
            assertEquals(
                    "locks-you-out",
                    reason(ui.put("/api/admin/providers/local", "{\"enabled\":false}")));
        }
    }

    /**
     * The same clash as a property with a mail preset, read from the database at start: the
     * verification in force (stored, or the property) with mail stored off stops the start.
     */
    @Test
    void verificationWithMailOffInTheDatabaseStopsTheStart() throws SQLException {
        Path data = temp.resolve("data");

        try (RunningUi ui = RunningUi.start(data)) {
            SettingRepository settings = ui.bean(SettingRepository.class);
            settings.put("smtp.enabled", "false");
            settings.put("registration.local-email-verification", "true");
        }

        assertTrue(
                startFailure(data, Map.of())
                        .contains(
                                "Cannot start: local accounts must confirm their e-mail address"
                                        + " (registration.local-email-verification is true, from"
                                        + " the database), but mail is off (from the database)"));

        // The operator's way out: the stored setting removed (the app cannot start to do it).
        try (Connection c = RunningUi.connect(data);
                Statement st = c.createStatement()) {
            st.executeUpdate(
                    "DELETE FROM setting WHERE name = 'registration.local-email-verification'");
        }

        assertTrue(
                startFailure(
                                data,
                                Map.of("ratchet.ui.registration.local-email-verification", "true"))
                        .contains(
                                "(registration.local-email-verification is true, from"
                                        + " ratchet.ui.registration.local-email-verification), but"
                                        + " mail is off (from the database)"));

        try (RunningUi ui = RunningUi.start(data)) {
            assertFalse(
                    ui.bean(RegistrationSettingService.class).current().localEmailVerification(),
                    "without the property the start goes on");
        }
    }

    private static String startFailure(Path data, Map<String, String> properties) {
        Throwable e =
                assertThrows(Throwable.class, () -> RunningUi.start(data, properties).close());
        StringBuilder chain = new StringBuilder();

        for (Throwable t = e; t != null; t = t.getCause()) {
            chain.append(t.getMessage()).append('\n');
        }

        return chain.toString();
    }

    private String token(int count, String to) {
        return "{\"token\":\"" + TestMail.token(mail.last(count, to)) + "\"}";
    }

    private static String reason(RunningUi.Reply r) {
        JsonNode reason = r.json().get("reason");

        if (reason == null) {
            throw new AssertionError("no reason in " + r);
        }

        return reason.asString();
    }

    private static String account(String userName, String email) {
        return "{\"userName\":\""
                + userName
                + "\",\"password\":\""
                + PASSWORD
                + "\""
                + (email == null ? "" : ",\"email\":\"" + email + "\"")
                + "}";
    }
}
