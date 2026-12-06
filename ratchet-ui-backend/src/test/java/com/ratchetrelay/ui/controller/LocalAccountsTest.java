package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeGitHub;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.SignInFixture;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.model.auth.LoginMethodChange;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * Local accounts: wizard step 9, registration, sign-in, the limiter, the audit log; whole app on
 * SQLite.
 */
public class LocalAccountsTest {

    private static final String PASSWORD = "correct horse battery";

    @TempDir Path temp;

    private FakeOidcProvider idp;
    private FakeGitHub github;

    @BeforeEach
    void startProviders() {
        idp = FakeOidcProvider.start();
        github = FakeGitHub.start();
    }

    @AfterEach
    void stopProviders() {
        idp.close();
        github.close();
    }

    @Test
    void stepNineMakesAnActiveLocalAccount() throws SQLException {
        Path data = temp.resolve("data");

        try (RunningUi ui = SignInFixture.start(data, github)) {
            ui.setupThroughMasterKey(ui.baseUrl());
            assertEquals(
                    "out_of_order",
                    ui.post("/api/setup/first-account", account("root", PASSWORD))
                            .json()
                            .get("reason")
                            .asString(),
                    "steps 5 to 7 first");
            idp.client("ratchet-ui", SignInFixture.SECRET);
            expect(
                    201,
                    ui.post(
                            "/api/setup/login-methods",
                            "{\"kind\":\"oidc\",\"slug\":\"corp\",\"issuer\":\""
                                    + idp.issuer()
                                    + "\",\"clientId\":\"ratchet-ui\",\"clientSecret\":\""
                                    + SignInFixture.SECRET
                                    + "\"}"));
            expect(200, ui.put("/api/setup/registration", "{\"mode\":\"approval\"}"));
            expect(200, ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":false}"));
            expect(200, ui.put("/api/setup/smtp", "{\"enabled\":false}"));
            assertEquals(
                    "invalid",
                    ui.post("/api/setup/first-account", account("root", PASSWORD))
                            .json()
                            .get("reason")
                            .asString(),
                    "local accounts are off");
            expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}"));

            RunningUi.Browser stranger = ui.freshClient();
            assertEquals(
                    401,
                    stranger.post("/api/setup/first-account", account("root", PASSWORD)).status());
            assertEquals(
                    "setup",
                    stranger.post("/api/auth/login", login("root", PASSWORD))
                            .json()
                            .get("reason")
                            .asString(),
                    "no sign-in outside the setup session during setup");
            assertEquals(
                    "setup",
                    ui.post("/api/auth/register", account("root", PASSWORD))
                            .json()
                            .get("reason")
                            .asString(),
                    "registration waits for setup");

            assertEquals(
                    400,
                    ui.post("/api/setup/first-account", account("root", "too-short")).status());
            assertEquals(
                    400, ui.post("/api/setup/first-account", account("ro", PASSWORD)).status());
            String before = ui.browser().cookie("JSESSIONID");
            RunningUi.Reply made =
                    expect(
                            201,
                            ui.post(
                                    "/api/setup/first-account",
                                    "{\"userName\":\"Root\",\"password\":\""
                                            + PASSWORD
                                            + "\",\"name\":\"The Root\"}"));
            assertEquals(
                    "todo", made.step("FIRST_ACCOUNT"), "step 9 also needs an unlock method (U3a)");
            assertNotEquals(before, ui.browser().cookie("JSESSIONID"));
            expect(
                    204,
                    ui.put(
                            "/api/session/passphrase",
                            "{\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}"));
            assertEquals("done", ui.get("/api/setup").step("FIRST_ACCOUNT"));
            JsonNode session = expect(200, ui.get("/api/session")).json();
            assertEquals("active", session.get("state").asString(), "active under approval");
            assertEquals("root", session.get("userName").asString(), "user names in lower case");
            assertEquals("The Root", session.get("name").asString());
            assertEquals("local", session.get("methods").get(0).get("slug").asString());
            assertTrue(session.get("setup").asBoolean());
            assertEquals(
                    "already_done",
                    ui.post("/api/setup/first-account", account("other", PASSWORD))
                            .json()
                            .get("reason")
                            .asString());

            // The setup session signs in again with the password; others still cannot during setup.
            expect(204, ui.post("/api/session/logout", ""));
            ui.openSetupSession();
            JsonNode again =
                    expect(200, ui.post("/api/auth/login", login("ROOT", PASSWORD))).json();
            assertTrue(again.get("setup").asBoolean());
        }

        try (Connection c =
                        DriverManager.getConnection(
                                "jdbc:sqlite:" + data.resolve("ratchet-ui.db"));
                Statement s = c.createStatement();
                ResultSet rs = s.executeQuery("SELECT password_hash FROM local_credential")) {
            assertTrue(rs.next());
            assertTrue(
                    rs.getString(1).startsWith("{bcrypt}$2"),
                    "bcrypt through the delegating encoder");
            assertFalse(rs.getString(1).contains(PASSWORD));
        }
    }

    @Test
    void registerSignInAndTheLimiter() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "approval", List.of("example.com"));
            expect(201, ui.post("/api/setup/first-account", account("root", PASSWORD)));
            SignInFixture.finishSetup(ui);

            RunningUi.Browser frank = ui.freshClient();
            assertEquals(400, frank.post("/api/auth/register", account("frank", "short")).status());
            assertEquals(
                    400,
                    frank.post("/api/auth/register", account("frank", "frank-is-my-password"))
                            .status(),
                    "the password holds the user name");
            assertEquals(
                    400, frank.post("/api/auth/register", account("fr ank", PASSWORD)).status());
            JsonNode registered =
                    expect(201, frank.post("/api/auth/register", account("frank", PASSWORD)))
                            .json();
            assertEquals(
                    "pending",
                    registered.get("state").asString(),
                    "approval; the domain list does not apply");
            assertEquals(403, frank.get("/api/clusters").status());
            assertEquals(
                    "exists",
                    ui.freshClient()
                            .post("/api/auth/register", account("FRANK", PASSWORD))
                            .json()
                            .get("reason")
                            .asString(),
                    "user names ignore case");

            // An unknown user and a wrong password get the same answer.
            RunningUi.Browser guess = ui.freshClient();
            RunningUi.Reply unknown = guess.post("/api/auth/login", login("nobody", PASSWORD));
            RunningUi.Reply wrong = guess.post("/api/auth/login", login("frank", PASSWORD + "x"));
            assertEquals(401, unknown.status());
            assertEquals(unknown.status(), wrong.status());
            assertEquals(unknown.json().get("detail"), wrong.json().get("detail"));
            assertEquals("wrong-credentials", wrong.json().get("reason").asString());
            assertEquals(401, guess.get("/api/session").status());

            JsonNode signedIn =
                    expect(200, guess.post("/api/auth/login", login("Frank", PASSWORD))).json();
            assertEquals(registered.get("id").asLong(), signedIn.get("id").asLong());

            // Five failures a minute per user name: frank has one; four more from another address.
            RunningUi.Browser v6 = ui.freshClient("[::1]");

            for (int i = 0; i < 4; i++) {
                assertEquals(
                        401,
                        v6.post("/api/auth/login", login("frank", "wrong-password-" + i)).status());
            }

            assertEquals(
                    "limited",
                    v6.post("/api/auth/login", login("frank", PASSWORD))
                            .json()
                            .get("reason")
                            .asString(),
                    "frank is limited, even with the right password");
            expect(200, v6.post("/api/auth/login", login("root", PASSWORD)));
            // ... and per client address: 127.0.0.1 has two; three more, then even root is refused
            // there.
            RunningUi.Browser v4 = ui.freshClient();

            for (int i = 0; i < 3; i++) {
                assertEquals(
                        401, v4.post("/api/auth/login", login("nobody" + i, PASSWORD)).status());
            }

            assertEquals(429, v4.post("/api/auth/login", login("root", PASSWORD)).status());

            // A disabled user, with the right password, is told so.
            SignInFixture.makeAdmin(ui);
            expect(
                    200,
                    ui.post("/api/admin/users/" + registered.get("id").asLong() + "/disable", ""));
            assertEquals(401, frank.get("/api/session").status(), "the session ended");

            // The local method off: no sign-in, no registration.
            ui.bean(LoginMethodService.class)
                    .update("local", LoginMethodChange.builder().enabled(false).build());
            assertEquals(
                    "method-off",
                    ui.freshClient()
                            .post("/api/auth/register", account("gina", PASSWORD))
                            .json()
                            .get("reason")
                            .asString());
            assertFalse(
                    ui.freshClient()
                            .get("/api/auth/methods")
                            .json()
                            .get("localSignIn")
                            .asBoolean());

            List<String> actions = new ArrayList<>();
            List<AuditEvent> events =
                    new ArrayList<>(
                            ui.bean(AuditService.class)
                                    .find(AuditQuery.builder().action("auth.").build()));
            events.addAll(
                    ui.bean(AuditService.class).find(AuditQuery.builder().action("user.").build()));
            events.sort((a, b) -> Long.compare(a.id().orElseThrow(), b.id().orElseThrow()));

            for (AuditEvent e : events) {
                actions.add(
                        e.action()
                                + ":"
                                + e.outcome().id()
                                + ":"
                                + e.userId().map(String::valueOf).orElse("-"));
                assertFalse(
                        e.toString().contains(PASSWORD)
                                || e.details().toString().contains(PASSWORD));
                assertFalse(
                        e.details().toString().contains("nobody"),
                        "an unknown user name is not recorded");
            }

            String frankId = registered.get("id").asString();
            List<String> expected =
                    new ArrayList<>(
                            List.of(
                                    "user.register:ok:1",
                                    "auth.sign-in:ok:1",
                                    "user.register:ok:" + frankId,
                                    "auth.sign-in:ok:" + frankId,
                                    "auth.sign-in:failed:-",
                                    "auth.sign-in:failed:" + frankId,
                                    "auth.sign-in:ok:" + frankId,
                                    "auth.sign-in:failed:" + frankId,
                                    "auth.sign-in:failed:" + frankId,
                                    "auth.sign-in:failed:" + frankId,
                                    "auth.sign-in:failed:" + frankId,
                                    "auth.sign-in:denied:-",
                                    "auth.sign-in:ok:1",
                                    "auth.sign-in:failed:-",
                                    "auth.sign-in:failed:-",
                                    "auth.sign-in:failed:-",
                                    "auth.sign-in:denied:-",
                                    "user.disable:ok:1"));
            assertEquals(expected, actions);
            AuditEvent unknownEvent = events.get(4);
            assertNull(
                    unknownEvent.userId().orElse(null),
                    "an unknown user name: a failure with no user");
            assertEquals("local", unknownEvent.target().orElseThrow());
            assertEquals("0:0:0:0:0:0:0:1", events.get(11).client().orElseThrow());
        }
    }

    private static String account(String userName, String password) {
        return "{\"userName\":\"" + userName + "\",\"password\":\"" + password + "\"}";
    }

    private static String login(String userName, String password) {
        return "{\"userName\":\"" + userName + "\",\"password\":\"" + password + "\"}";
    }
}
