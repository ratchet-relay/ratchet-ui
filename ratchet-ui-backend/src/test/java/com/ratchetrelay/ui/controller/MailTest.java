package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeGitHub;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.SignInFixture;
import com.ratchetrelay.ui.TestMail;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.AuditService;
import jakarta.mail.internet.MimeMessage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * Mail (U2d): wizard step 8 and the admin API (settings count once their check code comes back),
 * local accounts' addresses confirmed by link, password reset by mail, and what happens without
 * mail. Whole app against an SMTP server in the test JVM.
 */
public class MailTest {

    private static final String PASSWORD = "correct horse battery";
    private static final String NEW_PASSWORD = "a brand new password";
    private static final String WRONG_SMTP_PASSWORD = "wrong-smtp-password-987";

    @TempDir Path temp;

    private FakeOidcProvider idp;
    private FakeGitHub github;
    private TestMail mail;
    private final AtomicInteger clients = new AtomicInteger();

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
    void stepEightTurnsMailOnOnlyWhenTheCodeComesBack() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughRecovery(ui, idp, github, "open", List.of());
            // With local accounts confirming their address, SMTP comes before the first account.
            expect(200, ui.put("/api/setup/authentication", "{\"localEmailVerification\":true}"));
            assertEquals("smtp", ui.get("/api/setup").json().get("next").asString());
            assertTrue(expect(200, ui.get("/api/setup/smtp")).json().get("enabled").isNull());
            assertEquals(
                    "out_of_order",
                    reason(
                            ui.post(
                                    "/api/setup/first-account",
                                    account("root", "root@example.com"))));

            assertEquals(
                    "invalid",
                    reason(
                            ui.put(
                                    "/api/setup/smtp",
                                    "{\"enabled\":true,\"host\":\"smtp.example.com\","
                                            + "\"security\":\"none\",\"from\":\"ui@example.com\",\"testTo\":\"a@example.com\"}")),
                    "none is local only");
            assertEquals(
                    "invalid",
                    reason(
                            ui.put(
                                    "/api/setup/smtp",
                                    "{\"enabled\":true,\"host\":\"localhost\","
                                            + "\"from\":\"not an address\",\"testTo\":\"a@example.com\"}")));
            assertEquals(
                    "invalid",
                    reason(ui.put("/api/setup/smtp", "{\"host\":\"localhost\"}")),
                    "enabled is needed");

            // A wrong password: 502 with the server's reply, never the password.
            RunningUi.Reply wrong =
                    ui.put(
                            "/api/setup/smtp",
                            mail.settings("starttls", WRONG_SMTP_PASSWORD, "admin@example.com"));
            assertEquals(502, wrong.status(), wrong.body());
            assertEquals("smtp-failed", reason(wrong));
            assertTrue(wrong.json().get("smtpReply").asString().startsWith("535"), wrong.body());
            assertFalse(wrong.body().contains(WRONG_SMTP_PASSWORD));
            // Implicit TLS against the plain SMTP port fails too.
            RunningUi.Reply tlsOnPlain =
                    ui.put(
                            "/api/setup/smtp",
                            mail.settings("starttls", TestMail.PASSWORD, "admin@example.com")
                                    .replace("\"starttls\"", "\"tls\""));
            assertEquals(502, tlsOnPlain.status(), tlsOnPlain.body());
            assertEquals("todo", ui.get("/api/setup").step("smtp"));

            // The right settings: 202 and a code by mail; the step waits for the code.
            JsonNode sent =
                    expect(
                                    202,
                                    ui.put(
                                            "/api/setup/smtp",
                                            mail.settings(
                                                    "starttls",
                                                    TestMail.PASSWORD,
                                                    "admin@example.com")))
                            .json();
            assertEquals("admin@example.com", sent.get("pendingTo").asString());
            assertTrue(sent.get("enabled").isNull());
            MimeMessage check = mail.last(1, "admin@example.com");
            assertEquals("Ratchet UI mail check", TestMail.subject(check));
            assertTrue(TestMail.text(check).contains(ui.baseUrl()), TestMail.text(check));
            String code = TestMail.code(check);
            assertEquals("todo", ui.get("/api/setup").step("smtp"));

            RunningUi.Browser other = ui.freshClient();
            other.openSetupSession();
            assertEquals(
                    "state",
                    reason(other.post("/api/setup/smtp/confirm", code(code))),
                    "only the session that asked");
            assertEquals(
                    "code-wrong",
                    reason(ui.post("/api/setup/smtp/confirm", code(wrongCode(code)))));
            JsonNode on = expect(200, ui.post("/api/setup/smtp/confirm", code(code))).json();
            assertTrue(on.get("enabled").asBoolean());
            assertEquals("localhost", on.get("host").asString());
            assertEquals("starttls", on.get("security").asString());
            assertTrue(on.get("passwordSet").asBoolean());
            assertFalse(on.toString().contains(TestMail.PASSWORD));
            assertEquals("done", ui.get("/api/setup").step("smtp"));
            assertEquals("first-account", ui.get("/api/setup").json().get("next").asString());
            assertEquals(
                    "state",
                    reason(ui.post("/api/setup/smtp/confirm", code(code))),
                    "a code works once");
            String sealed = ui.bean(SettingRepository.class).get("smtp.password").orElseThrow();
            assertFalse(sealed.contains(TestMail.PASSWORD), "sealed with the master key");

            // Step 9 needs an address now; a link confirms it, signed out too.
            assertEquals(
                    "invalid", reason(ui.post("/api/setup/first-account", account("root", null))));
            assertEquals(
                    "invalid",
                    reason(
                            ui.post(
                                    "/api/setup/first-account",
                                    account("root", "Root <r@example.com>"))));
            expect(201, ui.post("/api/setup/first-account", account("root", "Root@Example.com")));
            JsonNode session = expect(200, ui.get("/api/session")).json();
            assertEquals("root@example.com", session.get("pendingEmail").asString());
            assertTrue(session.get("email").isNull());
            MimeMessage confirm = mail.last(2, "root@example.com");
            assertEquals("Confirm your e-mail address for Ratchet UI", TestMail.subject(confirm));
            assertTrue(
                    TestMail.text(confirm).contains(ui.baseUrl() + "/confirm-email#token="),
                    TestMail.text(confirm));
            String token = TestMail.token(confirm);
            assertEquals(
                    "token-invalid",
                    reason(ui.freshClient().post("/api/auth/email/confirm", token("nope"))));
            expect(204, ui.freshClient().post("/api/auth/email/confirm", token(token)));
            session = expect(200, ui.get("/api/session")).json();
            assertEquals("root@example.com", session.get("email").asString());
            assertTrue(session.get("emailVerified").asBoolean());
            assertTrue(session.get("pendingEmail").isNull());
            assertEquals(
                    "token-invalid",
                    reason(ui.freshClient().post("/api/auth/email/confirm", token(token))));

            List<String> actions =
                    noSecretsInTheAuditLog(ui, token, code, TestMail.PASSWORD, WRONG_SMTP_PASSWORD);

            for (String a :
                    List.of(
                            "smtp.check:failed",
                            "smtp.check:ok",
                            "smtp.check-confirm:failed",
                            "settings.smtp:ok",
                            "user.email-confirm-sent:ok",
                            "user.email-confirm:failed",
                            "user.email-confirmed:ok")) {
                assertTrue(actions.contains(a), a + " in " + actions);
            }
        }
    }

    @Test
    void adminChangesWaitForTheirCodeWhileTheOldSettingsStay() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughRecovery(ui, idp, github, "open", List.of());
            mailBeforeTheFirstAccount(ui);
            expect(201, ui.post("/api/setup/first-account", account("root", "root@example.com")));
            verificationOff(ui);
            mail.waitFor(2);
            SignInFixture.finishSetup(ui);
            SignInFixture.makeAdmin(ui);

            // New settings (implicit TLS) wait for their code; the old ones stay in use and in
            // view.
            JsonNode waiting =
                    expect(
                                    202,
                                    ui.put(
                                            "/api/admin/smtp",
                                            mail.settings(
                                                    "tls", TestMail.PASSWORD, "admin@example.com")))
                            .json();
            assertEquals("starttls", waiting.get("security").asString());
            assertEquals("admin@example.com", waiting.get("pendingTo").asString());
            String code = TestMail.code(mail.last(3, "admin@example.com"));
            JsonNode tls = expect(200, ui.post("/api/admin/smtp/confirm", code(code))).json();
            assertEquals("tls", tls.get("security").asString());
            assertEquals(mail.smtpsPort(), tls.get("port").asInt());

            // A password left out keeps the stored one: the check mail goes out with it.
            String noPassword =
                    mail.settings("tls", "x", "admin@example.com")
                            .replace(",\"password\":\"x\"", "");
            expect(202, ui.put("/api/admin/smtp", noPassword));
            expect(
                    200,
                    ui.post(
                            "/api/admin/smtp/confirm",
                            code(TestMail.code(mail.last(4, "admin@example.com")))));

            // Off at once; reset is then not available. Non-admins get 403.
            assertFalse(
                    expect(200, ui.put("/api/admin/smtp", "{\"enabled\":false}"))
                            .json()
                            .get("enabled")
                            .asBoolean());
            assertFalse(ui.get("/api/auth/methods").json().get("passwordReset").asBoolean());
            RunningUi.Browser bob = ui.freshClient();
            expect(201, bob.post("/api/auth/register", account("bob", null)));
            assertEquals(403, bob.get("/api/admin/smtp").status());
            assertEquals(403, bob.put("/api/admin/smtp", "{\"enabled\":false}").status());
        }
    }

    @Test
    void passwordResetByMail() {
        Map<String, String> properties = new HashMap<>(github.properties());
        properties.put("server.forward-headers-strategy", "native");

        try (RunningUi ui = RunningUi.start(temp.resolve("data"), properties)) {
            SignInFixture.setupThroughRecovery(ui, idp, github, "open", List.of());
            mailBeforeTheFirstAccount(ui);
            expect(201, ui.post("/api/setup/first-account", account("root", "root@example.com")));
            verificationOff(ui);
            confirmLink(ui, 2, "root@example.com");
            SignInFixture.finishSetup(ui);
            long root = SignInFixture.makeAdmin(ui);
            JsonNode methods = ui.get("/api/auth/methods").json();
            assertTrue(methods.get("passwordReset").asBoolean());
            assertTrue(methods.get("emailRequired").asBoolean());

            RunningUi.Browser a1 = client(ui);
            assertEquals(
                    "invalid",
                    reason(a1.post("/api/auth/register", account("alice", null))),
                    "an address is needed");
            long alice =
                    expect(
                                    201,
                                    a1.post(
                                            "/api/auth/register",
                                            account("alice", "alice@example.com")))
                            .json()
                            .get("id")
                            .asLong();
            assertEquals(
                    "email-taken",
                    reason(
                            client(ui)
                                    .post(
                                            "/api/auth/register",
                                            account("carol", "root@example.com"))));
            confirmLink(ui, 3, "alice@example.com");
            RunningUi.Browser a2 = client(ui);
            expect(200, a2.post("/api/auth/login", login("alice", PASSWORD)));

            // Unknown and known addresses get the same answer; only the known one gets a mail.
            RunningUi.Reply unknown =
                    client(ui).post("/api/auth/password-reset", email("nobody@example.com"));
            RunningUi.Reply known =
                    client(ui).post("/api/auth/password-reset", email("Alice@Example.com"));
            assertEquals(202, unknown.status());
            assertEquals(known.status(), unknown.status());
            assertEquals(known.body(), unknown.body());
            assertEquals(
                    "invalid",
                    reason(client(ui).post("/api/auth/password-reset", email("not an address"))));
            MimeMessage first = mail.last(4, "alice@example.com");
            assertEquals("Reset your Ratchet UI password", TestMail.subject(first));
            assertTrue(TestMail.text(first).contains("\"alice\""), TestMail.text(first));
            assertTrue(
                    TestMail.text(first).contains(ui.baseUrl() + "/reset-password#token="),
                    TestMail.text(first));
            String t1 = TestMail.token(first);

            // A new link replaces the old one.
            expect(202, client(ui).post("/api/auth/password-reset", email("alice@example.com")));
            String t2 = TestMail.token(mail.last(5, "alice@example.com"));
            assertEquals(5, mail.received().size(), "no mail for the unknown address");
            assertEquals(
                    "token-invalid",
                    reason(
                            client(ui)
                                    .post(
                                            "/api/auth/password-reset/confirm",
                                            reset(t1, NEW_PASSWORD))));
            assertEquals(
                    "invalid",
                    reason(
                            client(ui)
                                    .post("/api/auth/password-reset/confirm", reset(t2, "short"))));
            expect(
                    204,
                    client(ui).post("/api/auth/password-reset/confirm", reset(t2, NEW_PASSWORD)));
            assertEquals(
                    "token-invalid",
                    reason(
                            client(ui)
                                    .post(
                                            "/api/auth/password-reset/confirm",
                                            reset(t2, PASSWORD + "!"))),
                    "a link works once");

            // Every session of the user ends; others stay. The new password signs in, the old does
            // not.
            assertEquals(401, a1.get("/api/session").status());
            assertEquals(401, a2.get("/api/session").status());
            assertEquals(root, expect(200, ui.get("/api/session")).json().get("id").asLong());
            assertEquals(
                    401, client(ui).post("/api/auth/login", login("alice", PASSWORD)).status());
            expect(200, client(ui).post("/api/auth/login", login("alice", NEW_PASSWORD)));
            MimeMessage notice = mail.last(6, "alice@example.com");
            assertEquals("Your Ratchet UI password was reset", TestMail.subject(notice));

            // A password change ends outstanding links; so does time.
            expect(202, client(ui).post("/api/auth/password-reset", email("root@example.com")));
            String t3 = TestMail.token(mail.last(7, "root@example.com"));
            RunningUi.Browser r2 = client(ui);
            expect(200, r2.post("/api/auth/login", login("root", PASSWORD)));
            expect(
                    204,
                    r2.put(
                            "/api/session/password",
                            "{\"currentPassword\":\""
                                    + PASSWORD
                                    + "\",\"newPassword\":\""
                                    + NEW_PASSWORD
                                    + "\"}"));
            assertEquals(
                    401, ui.get("/api/session").status(), "an own change ends the other sessions");
            expect(200, r2.get("/api/session"));
            assertEquals(
                    "token-invalid",
                    reason(
                            client(ui)
                                    .post(
                                            "/api/auth/password-reset/confirm",
                                            reset(t3, PASSWORD))));
            expect(202, client(ui).post("/api/auth/password-reset", email("root@example.com")));
            String t4 = TestMail.token(mail.last(8, "root@example.com"));
            ui.bean(Database.class).jdbc().sql("UPDATE email_token SET expires_at = 1").update();
            assertEquals(
                    "token-invalid",
                    reason(
                            client(ui)
                                    .post(
                                            "/api/auth/password-reset/confirm",
                                            reset(t4, PASSWORD))));

            // A disabled user gets no mail (the outbox sends in order, so root's mail comes after
            // any for alice).
            expect(200, r2.post("/api/admin/users/" + alice + "/disable", "{}"));
            expect(202, client(ui).post("/api/auth/password-reset", email("alice@example.com")));
            expect(202, client(ui).post("/api/auth/password-reset", email("root@example.com")));
            List<MimeMessage> all = mail.waitFor(9);
            assertEquals(9, all.size());
            assertEquals(
                    4,
                    all.stream()
                            .filter(m -> TestMail.recipient(m).equals("alice@example.com"))
                            .count(),
                    "alice: confirmation, two links, the notice; nothing once disabled");

            // Three mails an hour per address, then silence; five requests a minute per client,
            // then 429.
            expect(202, client(ui).post("/api/auth/password-reset", email("root@example.com")));
            List<AuditEvent> limited =
                    ui.bean(AuditService.class)
                            .find(
                                    AuditQuery.builder()
                                            .action("user.password-reset-requested")
                                            .limit(1)
                                            .build());
            assertEquals("limited", limited.get(0).details().get("reason"));
            RunningUi.Browser busy = client(ui);

            for (int i = 0; i < 5; i++) {
                expect(202, busy.post("/api/auth/password-reset", email("x" + i + "@example.com")));
            }

            assertEquals(
                    429, busy.post("/api/auth/password-reset", email("y@example.com")).status());
            RunningUi.Browser guesser = client(ui);

            for (int i = 0; i < 5; i++) {
                assertEquals(
                        "token-invalid",
                        reason(
                                guesser.post(
                                        "/api/auth/password-reset/confirm",
                                        reset("guess" + i, NEW_PASSWORD))));
            }

            assertEquals(
                    429,
                    guesser.post("/api/auth/password-reset/confirm", reset(t4, NEW_PASSWORD))
                            .status());

            List<String> actions =
                    noSecretsInTheAuditLog(ui, t1, t2, t3, t4, NEW_PASSWORD, "nobody@example.com");
            assertTrue(
                    actions.contains("user.password-reset-requested:denied"), actions.toString());
            assertTrue(actions.contains("user.password-reset:ok"), actions.toString());
            assertTrue(actions.contains("user.password-reset:failed"), actions.toString());
        }
    }

    @Test
    void anAddressChangeWaitsForItsLinkAndLocalAccountsNeverLink() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughRecovery(ui, idp, github, "open", List.of());
            mailBeforeTheFirstAccount(ui);
            expect(201, ui.post("/api/setup/first-account", account("root", "root@example.com")));
            verificationOff(ui);
            confirmLink(ui, 2, "root@example.com");
            SignInFixture.finishSetup(ui);

            String change =
                    "{\"email\":\"root@example.org\",\"currentPassword\":\"" + PASSWORD + "\"}";
            assertEquals(
                    "wrong-credentials",
                    reason(
                            ui.put(
                                    "/api/session/email",
                                    change.replace(PASSWORD, "not the password"))));
            assertEquals(
                    "invalid",
                    reason(
                            ui.put(
                                    "/api/session/email",
                                    "{\"email\":\"root@example.com\",\"currentPassword\":\""
                                            + PASSWORD
                                            + "\"}")),
                    "the address already");
            assertEquals(
                    "root@example.org",
                    expect(202, ui.put("/api/session/email", change))
                            .json()
                            .get("pendingEmail")
                            .asString());
            JsonNode session = ui.get("/api/session").json();
            assertEquals(
                    "root@example.com",
                    session.get("email").asString(),
                    "the confirmed one stays until the link");
            assertEquals("root@example.org", session.get("pendingEmail").asString());
            confirmLink(ui, 3, "root@example.org");
            assertEquals("root@example.org", ui.get("/api/session").json().get("email").asString());
            MimeMessage notice = mail.last(4, "root@example.com");
            assertEquals("Your Ratchet UI e-mail address changed", TestMail.subject(notice));

            // A provider vouching for the same address gets a user of its own, without the address.
            idp.nextUser(FakeOidcProvider.User.of("sso-root", "root@example.org", true));
            RunningUi.Browser sso = ui.freshClient();
            assertEquals("/", sso.signIn("corp"));
            JsonNode other = sso.get("/api/session").json();
            assertFalse(
                    other.get("id").asLong() == ui.get("/api/session").json().get("id").asLong(),
                    "not linked");
            assertTrue(other.get("email").isNull(), "the confirmed address is not taken");
            assertEquals("root@example.org", ui.get("/api/session").json().get("email").asString());

            // An OIDC user has no password, so no address change of its own.
            assertEquals(
                    "no-local-account",
                    reason(
                            sso.put(
                                    "/api/session/email",
                                    "{\"email\":\"sso@example.com\",\"currentPassword\":\"x\"}")));
        }
    }

    @Test
    void withoutMailNoAddressesAndNoResets() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "open", List.of());
            assertFalse(expect(200, ui.get("/api/setup/smtp")).json().get("enabled").asBoolean());
            assertEquals("done", ui.get("/api/setup").step("smtp"));
            assertEquals(
                    "invalid",
                    reason(
                            ui.post(
                                    "/api/setup/first-account",
                                    account("root", "root@example.com"))));
            expect(201, ui.post("/api/setup/first-account", account("root", null)));
            SignInFixture.finishSetup(ui);
            JsonNode methods = ui.get("/api/auth/methods").json();
            assertFalse(methods.get("passwordReset").asBoolean());
            assertFalse(methods.get("emailRequired").asBoolean());
            assertEquals(
                    "not-available",
                    reason(
                            ui.freshClient()
                                    .post("/api/auth/password-reset", email("root@example.com"))));
            assertEquals(
                    "not-available",
                    reason(
                            ui.put(
                                    "/api/session/email",
                                    "{\"email\":\"root@example.com\",\"currentPassword\":\""
                                            + PASSWORD
                                            + "\"}")));
            assertTrue(mail.received().isEmpty());
        }
    }

    @Test
    void presetsSetMailAndTheUiDoesNotChangeThem() {
        Map<String, String> presets = new HashMap<>(github.properties());
        presets.put("ratchet.ui.smtp.host", "localhost");
        presets.put("ratchet.ui.smtp.port", Integer.toString(mail.smtpPort()));
        presets.put("ratchet.ui.smtp.user-name", TestMail.USER);
        presets.put("ratchet.ui.smtp.password", TestMail.PASSWORD);
        presets.put("ratchet.ui.smtp.from", TestMail.USER);

        try (RunningUi ui = RunningUi.start(temp.resolve("data"), presets)) {
            assertEquals("preset", ui.get("/api/setup").step("smtp"));
            SignInFixture.setupThroughRecovery(ui, idp, github, "open", List.of());
            expect(201, ui.post("/api/setup/first-account", account("root", "root@example.com")));
            JsonNode view = expect(200, ui.get("/api/setup/smtp")).json();
            assertTrue(view.get("preset").asBoolean());
            assertTrue(view.get("enabled").asBoolean());
            assertEquals("starttls", view.get("security").asString());
            assertEquals("preset", reason(ui.put("/api/setup/smtp", "{\"enabled\":false}")));
            assertEquals(
                    "preset",
                    reason(
                            ui.put(
                                    "/api/setup/smtp",
                                    mail.settings("starttls", "x", "a@example.com"))));
            confirmLink(ui, 1, "root@example.com");
            assertTrue(
                    ui.bean(SettingRepository.class).get("smtp.password").isEmpty(),
                    "a preset is never stored");
        }

        try (RunningUi ui =
                RunningUi.start(temp.resolve("off"), Map.of("ratchet.ui.smtp.enabled", "false"))) {
            assertEquals("preset", ui.get("/api/setup").step("smtp"));
        }
    }

    /**
     * The wizard's SMTP step before the first account: the order when local accounts must confirm
     * their address (R5a), then mail on (code mail number 1).
     */
    private void mailBeforeTheFirstAccount(RunningUi ui) {
        expect(200, ui.put("/api/setup/authentication", "{\"localEmailVerification\":true}"));
        mailOn(ui, "/api/setup/smtp", "starttls", 1);
    }

    /** Local accounts no longer need a confirmed address, as these tests ran before R5a. */
    private void verificationOff(RunningUi ui) {
        expect(200, ui.put("/api/setup/authentication", "{\"localEmailVerification\":false}"));
    }

    /** Turns mail on through the API: settings, code mail number {@code count}, code back. */
    private void mailOn(RunningUi ui, String path, String security, int count) {
        expect(202, ui.put(path, mail.settings(security, TestMail.PASSWORD, "admin@example.com")));
        expect(
                200,
                ui.post(
                        path + "/confirm",
                        code(TestMail.code(mail.last(count, "admin@example.com")))));
    }

    /** Uses the confirmation link of mail number {@code count}, from a signed-out browser. */
    private void confirmLink(RunningUi ui, int count, String to) {
        expect(
                204,
                ui.freshClient()
                        .post(
                                "/api/auth/email/confirm",
                                token(TestMail.token(mail.last(count, to)))));
    }

    /** A browser with an address of its own (forwarded headers, where a test turns them on). */
    private RunningUi.Browser client(RunningUi ui) {
        return ui.freshClient().header("X-Forwarded-For", "203.0.113." + clients.incrementAndGet());
    }

    /** Checks no audit event holds any of the secrets; returns the events as action:outcome. */
    private static List<String> noSecretsInTheAuditLog(RunningUi ui, String... secrets) {
        List<String> actions = new ArrayList<>();

        for (AuditEvent e :
                ui.bean(AuditService.class).find(AuditQuery.builder().limit(1000).build())) {
            actions.add(e.action() + ":" + e.outcome().id());
            String all = e + " " + e.error().orElse("") + " " + e.details();

            for (String s : secrets) {
                assertFalse(
                        all.contains(s) || all.contains(s.replace("-", "")), e + " holds a secret");
            }
        }

        return actions;
    }

    private static String wrongCode(String code) {
        char last = code.charAt(code.length() - 1);
        return code.substring(0, code.length() - 1) + (last == '9' ? '0' : (char) (last + 1));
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

    private static String login(String userName, String password) {
        return "{\"userName\":\"" + userName + "\",\"password\":\"" + password + "\"}";
    }

    private static String code(String code) {
        return "{\"code\":\"" + code + "\"}";
    }

    private static String token(String token) {
        return "{\"token\":\"" + token + "\"}";
    }

    private static String email(String email) {
        return "{\"email\":\"" + email + "\"}";
    }

    private static String reset(String token, String password) {
        return "{\"token\":\"" + token + "\",\"newPassword\":\"" + password + "\"}";
    }
}
