package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeGitHub;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.PasskeyFlows;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.SignInFixture;
import com.ratchetrelay.ui.TestAuthenticator;
import com.ratchetrelay.ui.TestMail;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.repository.InstallRepository;
import com.ratchetrelay.ui.service.AuditService;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The wizard's order following the installer's choices, the first account right after the
 * authentication step (and SMTP when local accounts confirm their address), claimed once, its
 * session needed from then on, and the lock-out guard while going back (R5a), against the whole
 * application.
 */
public class WizardOrderTest {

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

    /** Without verification SMTP comes after recovery; with it, before the first account. */
    @Test
    void theOrderFollowsTheVerificationSetting() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            assertEquals(
                    List.of(
                            "token",
                            "public-url",
                            "database",
                            "master-key",
                            "authentication",
                            "first-account",
                            "registration",
                            "recovery",
                            "smtp",
                            "unlock",
                            "cluster"),
                    ids(ui.get("/api/setup")));
            assertEquals("token", ui.get("/api/setup").json().get("next").asString());
            SignInFixture.setupThroughAuthentication(ui, idp, github, List.of());
            assertEquals("done", ui.get("/api/setup").step("token"), "this session holds it");
            // Once started, every browser sees the token step done; one without a session meets
            // 403 at the steps.
            RunningUi.Browser other = ui.freshClient();
            assertEquals("done", other.get("/api/setup").step("token"));
            assertEquals("first-account", other.get("/api/setup").json().get("next").asString());
            assertEquals(401, other.get("/api/setup/authentication").status(), "no session");
            other.openSetupSession();
            expect(200, other.get("/api/setup/authentication"));
            assertEquals("first-account", ui.get("/api/setup").json().get("next").asString());

            expect(200, ui.put("/api/setup/authentication", "{\"localEmailVerification\":true}"));
            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals(
                    List.of(
                            "token",
                            "public-url",
                            "database",
                            "master-key",
                            "authentication",
                            "smtp",
                            "first-account",
                            "registration",
                            "recovery",
                            "unlock",
                            "cluster"),
                    ids(status));
            assertEquals(6, position(status, "smtp"));
            assertEquals("smtp", status.json().get("next").asString());
            assertEquals(
                    "out_of_order",
                    reason(ui.post("/api/setup/first-account", account("root", null))),
                    "SMTP first");
            assertEquals(
                    "state",
                    reason(ui.put("/api/setup/smtp", "{\"enabled\":false}")),
                    "confirming addresses needs mail");

            // Local accounts off: the question has no effect, and SMTP moves back.
            expect(200, ui.put("/api/setup/login-methods/local", "{\"enabled\":false}"));
            JsonNode auth = expect(200, ui.get("/api/setup/authentication")).json();
            assertTrue(auth.get("localEmailVerification").asBoolean());
            assertFalse(auth.get("localAccounts").asBoolean());
            assertEquals("first-account", ui.get("/api/setup").json().get("next").asString());
            assertEquals(9, position(ui.get("/api/setup"), "smtp"));
        }
    }

    /**
     * Verification on: SMTP, then a local first account that holds only the limited authority until
     * its address is confirmed; a restart signs it in again; the link ends the wait.
     */
    @Test
    void aLocalFirstAccountConfirmsItsAddressAcrossARestart() {
        Path data = temp.resolve("data");

        try (RunningUi ui = SignInFixture.start(data, github)) {
            SignInFixture.setupThroughAuthentication(ui, idp, github, List.of());
            expect(200, ui.put("/api/setup/authentication", "{\"localEmailVerification\":true}"));
            mailOn(ui);
            assertEquals("first-account", ui.get("/api/setup").json().get("next").asString());
            assertEquals(
                    "invalid",
                    reason(ui.post("/api/setup/first-account", account("root", null))),
                    "an address is needed");
            expect(201, ui.post("/api/setup/first-account", account("root", "root@example.com")));
            mail.waitFor(2);
            assertEquals("todo", ui.get("/api/setup").step("first-account"), "not confirmed yet");
            assertEquals("first-account", ui.get("/api/setup").json().get("next").asString());

            // The limited authority: its session, the link again, the open setup steps.
            assertEquals(200, ui.get("/api/session").status());
            assertEquals(403, ui.get("/api/session/passkeys").status());
            assertEquals(
                    403,
                    ui.put("/api/session/passphrase", "{\"passphrase\":\"a long passphrase\"}")
                            .status());
            expect(
                    202,
                    ui.put(
                            "/api/session/email",
                            "{\"email\":\"root@example.com\",\"currentPassword\":\""
                                    + PASSWORD
                                    + "\"}"));
            mail.waitFor(3);
            expect(200, ui.get("/api/setup/authentication"));
            assertEquals(
                    "out_of_order",
                    reason(ui.put("/api/setup/registration", "{\"mode\":\"open\"}")),
                    "the steps after the first account wait for the address");
            assertEquals(
                    "already_done",
                    reason(ui.post("/api/setup/first-account", account("other", null))));
        }

        // A restart: a new token; only the first account's session reaches the wizard.
        try (RunningUi ui = SignInFixture.start(data, github)) {
            RunningUi.Browser b = ui.browser();
            b.openSetupSession();
            expect(200, b.get("/api/setup"));
            assertEquals("first-account", reason(b.get("/api/setup/authentication")));
            assertEquals(
                    "first-account",
                    reason(b.put("/api/setup/registration", "{\"mode\":\"open\"}")));
            expect(200, b.post("/api/auth/login", login("root")));
            expect(200, b.get("/api/setup/authentication"));
            assertEquals(403, b.get("/api/session/passkeys").status(), "still limited");

            String token = TestMail.token(mail.last(3, "root@example.com"));
            expect(204, ui.freshClient().post("/api/auth/email/confirm", token(token)));
            assertEquals("done", b.get("/api/setup").step("first-account"));
            assertEquals("registration", b.get("/api/setup").json().get("next").asString());
            expect(200, b.get("/api/session/passkeys"));
            expect(200, b.put("/api/setup/registration", "{\"mode\":\"approval\"}"));
            expect(200, b.put("/api/setup/recovery", "{\"clearAdminsByDefault\":false}"));
            expect(204, b.put("/api/session/passphrase", "{\"passphrase\":\"a long passphrase\"}"));
            RunningUi.Reply status = b.get("/api/setup");
            assertEquals("done", status.step("unlock"));
            assertEquals("cluster", status.json().get("next").asString());

            // Turning mail off is refused while the setting is on; turning the setting off is not.
            assertEquals("state", reason(b.put("/api/setup/smtp", "{\"enabled\":false}")));
            expect(200, b.put("/api/setup/authentication", "{\"localEmailVerification\":false}"));
            expect(200, b.put("/api/setup/smtp", "{\"enabled\":false}"));

            List<String> verification = new ArrayList<>();

            for (AuditEvent e :
                    ui.bean(AuditService.class)
                            .find(
                                    AuditQuery.builder()
                                            .action("settings.local-email-verification")
                                            .build())) {
                verification.add(e.details().get("new"));
            }

            assertEquals(List.of("false", "true"), verification, "newest first");
        }
    }

    /**
     * Two setup sessions at once: the first account is claimed once; from then on the other session
     * reaches nothing in the wizard until it signs in as that account.
     */
    @Test
    void twoSetupSessionsAtOnce() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughAuthentication(ui, idp, github, List.of());
            RunningUi.Browser other = ui.freshClient();
            other.openSetupSession();
            // Nobody claimed the first account yet.
            expect(200, other.get("/api/setup/authentication"));

            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));
            long root = expect(200, ui.get("/api/session")).json().get("id").asLong();
            assertEquals(
                    root,
                    ui.bean(InstallRepository.class)
                            .find()
                            .orElseThrow()
                            .firstUserId()
                            .orElseThrow());
            assertEquals("done", ui.get("/api/setup").step("first-account"));

            assertEquals("first-account", reason(other.get("/api/setup/authentication")));
            assertEquals(
                    "first-account",
                    reason(other.post("/api/setup/first-account", account("second", null))));
            assertEquals(
                    "first-account",
                    reason(other.put("/api/setup/authentication", "{\"allowedDomains\":[]}")));
            idp.nextUser(FakeOidcProvider.User.of("second", "second@example.com", true));
            assertEquals("/?signin=refused&reason=setup", other.signIn("corp"));
            // Where setup stands stays open.
            expect(200, other.get("/api/setup"));

            // The claim holds across instances: an update that succeeds only while none is held.
            assertFalse(ui.bean(InstallRepository.class).claimFirstUser(root + 1));

            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", other.signIn("corp"));
            // Signed in as the first account.
            expect(200, other.get("/api/setup/authentication"));
        }
    }

    /**
     * Going back with the guards: the first account (through OIDC) may change the authentication
     * step, but not in a way that stops it signing in.
     */
    @Test
    void goingBackWithTheGuards() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughAuthentication(ui, idp, github, List.of());
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));

            assertEquals(
                    "locks-you-out",
                    reason(
                            ui.put(
                                    "/api/setup/authentication",
                                    "{\"allowedDomains\":[\"other.com\"]}")));
            expect(
                    200,
                    ui.put(
                            "/api/setup/authentication",
                            "{\"allowedDomains\":[\"example.com\",\"other.com\"]}"));
            assertEquals(
                    "locks-you-out",
                    reason(ui.put("/api/setup/login-methods/corp", "{\"enabled\":false}")));
            assertEquals("locks-you-out", reason(ui.delete("/api/setup/login-methods/corp")));
            expect(200, ui.put("/api/setup/login-methods/github", "{\"enabled\":false}"));
            expect(204, ui.delete("/api/setup/login-methods/local"));
            // The verification does not touch a provider login.
            expect(200, ui.put("/api/setup/authentication", "{\"localEmailVerification\":true}"));
            assertEquals(
                    List.of("example.com", "other.com"),
                    strings(ui.get("/api/setup/authentication").json().get("allowedDomains")));
        }
    }

    /** A local first account without a confirmed address cannot turn the verification on. */
    @Test
    void verificationLocksOutAnUnconfirmedLocalFirstAccount() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughAuthentication(ui, idp, github, List.of());
            expect(201, ui.post("/api/setup/first-account", account("root", null)));
            assertEquals(
                    "locks-you-out",
                    reason(
                            ui.put(
                                    "/api/setup/authentication",
                                    "{\"localEmailVerification\":true}")));
            assertEquals(
                    "locks-you-out",
                    reason(ui.put("/api/setup/login-methods/local", "{\"enabled\":false}")));
            assertFalse(
                    ui.get("/api/setup/authentication")
                            .json()
                            .get("localEmailVerification")
                            .asBoolean());

            // A ready passkey with passkey sign-in on is another way in.
            expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"passkey\"}"));
            expect(
                    201,
                    PasskeyFlows.enroll(
                            ui.browser(), new TestAuthenticator(ui.baseUrl()), "laptop"));
            expect(200, ui.put("/api/setup/authentication", "{\"localEmailVerification\":true}"));
            assertEquals(
                    "locks-you-out",
                    reason(ui.put("/api/setup/login-methods/passkey", "{\"enabled\":false}")));
        }
    }

    private void mailOn(RunningUi ui) {
        expect(
                202,
                ui.put(
                        "/api/setup/smtp",
                        mail.settings("starttls", TestMail.PASSWORD, "admin@example.com")));
        expect(
                200,
                ui.post(
                        "/api/setup/smtp/confirm",
                        "{\"code\":\"" + TestMail.code(mail.last(1, "admin@example.com")) + "\"}"));
    }

    private static List<String> ids(RunningUi.Reply status) {
        List<String> out = new ArrayList<>();

        for (JsonNode s : status.json().get("steps")) {
            out.add(s.get("id").asString());
        }

        return out;
    }

    private static int position(RunningUi.Reply status, String id) {
        for (JsonNode s : status.json().get("steps")) {
            if (s.get("id").asString().equals(id)) {
                return s.get("position").asInt();
            }
        }

        throw new AssertionError("no step " + id);
    }

    private static List<String> strings(JsonNode array) {
        List<String> out = new ArrayList<>();

        for (JsonNode n : array) {
            out.add(n.asString());
        }

        return out;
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

    private static String login(String userName) {
        return "{\"userName\":\"" + userName + "\",\"password\":\"" + PASSWORD + "\"}";
    }

    private static String token(String token) {
        return "{\"token\":\"" + token + "\"}";
    }
}
