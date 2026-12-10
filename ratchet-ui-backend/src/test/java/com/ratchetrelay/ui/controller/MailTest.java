package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeGitHub;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.PasskeyFlows;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.SignInFixture;
import com.ratchetrelay.ui.TestAuthenticator;
import com.ratchetrelay.ui.TestMail;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.EmailAddressService;
import jakarta.mail.internet.MimeMessage;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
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

  private static final String PASSWORD = "Correct-Horse-9";
  private static final String NEW_PASSWORD = "Brand-New-Pass-1";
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
          "outOfOrder", reason(ui.post("/api/setup/first-account", account("root@example.com"))));

      String noneOnARemoteHost =
          """
          {"enabled": true, "host": "smtp.example.com", "security": "none",
           "from": "ui@example.com", "testTo": "a@example.com"}
          """;
      assertEquals(
          "invalid", reason(ui.put("/api/setup/smtp", noneOnARemoteHost)), "none is local only");
      String badFrom =
          """
          {"enabled": true, "host": "localhost", "from": "not an address", "testTo": "a@example.com"}
          """;
      assertEquals("invalid", reason(ui.put("/api/setup/smtp", badFrom)));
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
      assertEquals("smtpFailed", reason(wrong));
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
      String settings = mail.settings("starttls", TestMail.PASSWORD, "admin@example.com");
      JsonNode sent = expect(202, ui.put("/api/setup/smtp", settings)).json();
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
      assertEquals("codeWrong", reason(ui.post("/api/setup/smtp/confirm", code(wrongCode(code)))));
      JsonNode on = expect(200, ui.post("/api/setup/smtp/confirm", code(code))).json();
      assertTrue(on.get("enabled").asBoolean());
      assertEquals("localhost", on.get("host").asString());
      assertEquals("starttls", on.get("security").asString());
      assertTrue(on.get("passwordSet").asBoolean());
      assertFalse(on.toString().contains(TestMail.PASSWORD));
      assertEquals("done", ui.get("/api/setup").step("smtp"));
      assertEquals("firstAccount", ui.get("/api/setup").json().get("next").asString());
      assertEquals(
          "state", reason(ui.post("/api/setup/smtp/confirm", code(code))), "a code works once");
      String sealed = ui.bean(SettingRepository.class).get("smtp.password").orElseThrow();
      assertFalse(sealed.contains(TestMail.PASSWORD), "sealed with the master key");

      // Step 9 needs an address now; a link confirms it, signed out too.
      assertEquals("invalid", reason(ui.post("/api/setup/first-account", account(null))));
      assertEquals(
          "invalid", reason(ui.post("/api/setup/first-account", account("Root <r@example.com>"))));
      expect(201, ui.post("/api/setup/first-account", account("Root@Example.com")));
      JsonNode session = expect(200, ui.get("/api/session")).json();
      assertEquals("root@example.com", session.get("pendingEmail").asString());
      assertTrue(session.get("email").isNull());
      MimeMessage confirm = mail.last(2, "root@example.com");
      assertEquals("Confirm your e-mail address for Ratchet UI", TestMail.subject(confirm));
      assertTrue(
          TestMail.text(confirm).contains(ui.baseUrl() + "/#/confirm-email?token="),
          TestMail.text(confirm));
      String token = TestMail.token(confirm);
      assertEquals(
          "tokenInvalid", reason(ui.freshClient().post("/api/auth/email/confirm", token("nope"))));
      expect(204, ui.freshClient().post("/api/auth/email/confirm", token(token)));
      session = expect(200, ui.get("/api/session")).json();
      assertEquals("root@example.com", session.get("email").asString());
      assertTrue(session.get("emailVerified").asBoolean());
      assertTrue(session.get("pendingEmail").isNull());
      assertEquals(
          "tokenInvalid", reason(ui.freshClient().post("/api/auth/email/confirm", token(token))));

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
      expect(201, ui.post("/api/setup/first-account", account("root@example.com")));
      verificationOff(ui);
      mail.waitFor(2);
      SignInFixture.finishSetup(ui);
      SignInFixture.makeAdmin(ui);

      // New settings (implicit TLS) wait for their code; the old ones stay in use and in
      // view.
      String implicitTls = mail.settings("tls", TestMail.PASSWORD, "admin@example.com");
      JsonNode waiting = expect(202, ui.put("/api/admin/smtp", implicitTls)).json();
      assertEquals("starttls", waiting.get("security").asString());
      assertEquals("admin@example.com", waiting.get("pendingTo").asString());
      String code = TestMail.code(mail.last(3, "admin@example.com"));
      JsonNode tls = expect(200, ui.post("/api/admin/smtp/confirm", code(code))).json();
      assertEquals("tls", tls.get("security").asString());
      assertEquals(mail.smtpsPort(), tls.get("port").asInt());

      // A password left out keeps the stored one: the check mail goes out with it.
      String noPassword =
          mail.settings("tls", "x", "admin@example.com").replace(",\"password\":\"x\"", "");
      expect(202, ui.put("/api/admin/smtp", noPassword));
      expect(
          200,
          ui.post(
              "/api/admin/smtp/confirm", code(TestMail.code(mail.last(4, "admin@example.com")))));

      // Mail stays on while local accounts are on (R7). Non-admins get 403.
      assertEquals("mailRequired", reason(ui.put("/api/admin/smtp", "{\"enabled\":false}")));
      assertTrue(ui.get("/api/auth/methods").json().get("passwordReset").asBoolean());
      RunningUi.Browser bob = ui.freshClient();
      expect(201, bob.post("/api/auth/register", account("bob@example.com")));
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
      expect(201, ui.post("/api/setup/first-account", account("root@example.com")));
      verificationOff(ui);
      confirmLink(ui, 2, "root@example.com");
      SignInFixture.finishSetup(ui);
      long root = SignInFixture.makeAdmin(ui);
      JsonNode methods = ui.get("/api/auth/methods").json();
      assertTrue(methods.get("passwordReset").asBoolean());
      assertTrue(methods.get("emailRequired").asBoolean());

      RunningUi.Browser a1 = client(ui);
      assertEquals(
          "invalid", reason(a1.post("/api/auth/register", account(null))), "an address is needed");
      long alice =
          expect(201, a1.post("/api/auth/register", account("alice@example.com")))
              .json()
              .get("id")
              .asLong();
      assertEquals(
          "emailTaken", reason(client(ui).post("/api/auth/register", account("root@example.com"))));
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
          "invalid", reason(client(ui).post("/api/auth/password-reset", email("not an address"))));
      MimeMessage first = mail.last(4, "alice@example.com");
      assertEquals("Reset your Ratchet UI password", TestMail.subject(first));
      assertTrue(
          TestMail.text(first).contains("account that signs in with this address"),
          TestMail.text(first));
      assertTrue(
          TestMail.text(first).contains(ui.baseUrl() + "/#/reset-password?token="),
          TestMail.text(first));
      String t1 = TestMail.token(first);

      // A new link replaces the old one.
      expect(202, client(ui).post("/api/auth/password-reset", email("alice@example.com")));
      String t2 = TestMail.token(mail.last(5, "alice@example.com"));
      assertEquals(5, mail.received().size(), "no mail for the unknown address");
      assertEquals(
          "tokenInvalid",
          reason(client(ui).post("/api/auth/password-reset/confirm", reset(t1, NEW_PASSWORD))));
      assertEquals(
          "invalid",
          reason(client(ui).post("/api/auth/password-reset/confirm", reset(t2, "short"))));
      expect(204, client(ui).post("/api/auth/password-reset/confirm", reset(t2, NEW_PASSWORD)));
      assertEquals(
          "tokenInvalid",
          reason(client(ui).post("/api/auth/password-reset/confirm", reset(t2, PASSWORD + "!"))),
          "a link works once");

      // Every session of the user ends; others stay. The new password signs in, the old does
      // not.
      assertEquals(401, a1.get("/api/session").status());
      assertEquals(401, a2.get("/api/session").status());
      assertEquals(root, expect(200, ui.get("/api/session")).json().get("id").asLong());
      assertEquals(401, client(ui).post("/api/auth/login", login("alice", PASSWORD)).status());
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
      assertEquals(401, ui.get("/api/session").status(), "an own change ends the other sessions");
      expect(200, r2.get("/api/session"));
      assertEquals(
          "tokenInvalid",
          reason(client(ui).post("/api/auth/password-reset/confirm", reset(t3, PASSWORD))));
      expect(202, client(ui).post("/api/auth/password-reset", email("root@example.com")));
      String t4 = TestMail.token(mail.last(8, "root@example.com"));
      ui.bean(Database.class).jdbc().sql("UPDATE email_token SET expires_at = 1").update();
      assertEquals(
          "tokenInvalid",
          reason(client(ui).post("/api/auth/password-reset/confirm", reset(t4, PASSWORD))));

      // A disabled user gets no mail (the outbox sends in order, so root's mail comes after
      // any for alice).
      expect(200, r2.post("/api/admin/users/" + alice + "/disable", "{}"));
      expect(202, client(ui).post("/api/auth/password-reset", email("alice@example.com")));
      expect(202, client(ui).post("/api/auth/password-reset", email("root@example.com")));
      List<MimeMessage> all = mail.waitFor(9);
      assertEquals(9, all.size());
      assertEquals(
          4,
          all.stream().filter(m -> TestMail.recipient(m).equals("alice@example.com")).count(),
          "alice: confirmation, two links, the notice; nothing once disabled");

      // Three mails an hour per address, then silence; five requests a minute per client,
      // then 429.
      expect(202, client(ui).post("/api/auth/password-reset", email("root@example.com")));
      List<AuditEvent> limited =
          ui.bean(AuditService.class)
              .find(AuditQuery.builder().action("user.password-reset-requested").limit(1).build());
      assertEquals("limited", limited.get(0).details().get("reason"));
      RunningUi.Browser busy = client(ui);

      for (int i = 0; i < 5; i++) {
        expect(202, busy.post("/api/auth/password-reset", email("x" + i + "@example.com")));
      }

      assertEquals(429, busy.post("/api/auth/password-reset", email("y@example.com")).status());
      RunningUi.Browser guesser = client(ui);

      for (int i = 0; i < 5; i++) {
        assertEquals(
            "tokenInvalid",
            reason(
                guesser.post(
                    "/api/auth/password-reset/confirm", reset("guess" + i, NEW_PASSWORD))));
      }

      assertEquals(
          429, guesser.post("/api/auth/password-reset/confirm", reset(t4, NEW_PASSWORD)).status());

      List<String> actions =
          noSecretsInTheAuditLog(ui, t1, t2, t3, t4, NEW_PASSWORD, "nobody@example.com");
      assertTrue(actions.contains("user.password-reset-requested:denied"), actions.toString());
      assertTrue(actions.contains("user.password-reset:ok"), actions.toString());
      assertTrue(actions.contains("user.password-reset:failed"), actions.toString());
    }
  }

  @Test
  void anAddressChangeWaitsForItsLinkAndLocalAccountsNeverLink() {
    try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
      SignInFixture.setupThroughRecovery(ui, idp, github, "open", List.of());
      mailBeforeTheFirstAccount(ui);
      expect(201, ui.post("/api/setup/first-account", account("root@example.com")));
      verificationOff(ui);
      confirmLink(ui, 2, "root@example.com");
      SignInFixture.finishSetup(ui);

      String change = "{\"email\":\"root@example.org\",\"currentPassword\":\"" + PASSWORD + "\"}";
      assertEquals(
          "wrongCredentials",
          reason(ui.put("/api/session/email", change.replace(PASSWORD, "not the password"))));
      assertEquals(
          "invalid",
          reason(
              ui.put(
                  "/api/session/email",
                  "{\"email\":\"root@example.com\",\"currentPassword\":\"" + PASSWORD + "\"}")),
          "the address already");
      assertEquals(
          "root@example.org",
          expect(202, ui.put("/api/session/email", change)).json().get("pendingEmail").asString());
      JsonNode session = ui.get("/api/session").json();
      assertEquals(
          "root@example.com",
          session.get("email").asString(),
          "the confirmed one stays until the link");
      assertEquals("root@example.org", session.get("pendingEmail").asString());
      assertEquals(
          401,
          ui.freshClient().post("/api/auth/login", loginAt("root@example.org", PASSWORD)).status(),
          "the new address signs in only once confirmed");
      expect(200, ui.freshClient().post("/api/auth/login", loginAt("root@example.com", PASSWORD)));
      confirmLink(ui, 3, "root@example.org");
      assertEquals("root@example.org", ui.get("/api/session").json().get("email").asString());
      assertEquals("root@example.org", ui.get("/api/session").json().get("localEmail").asString());
      expect(200, ui.freshClient().post("/api/auth/login", loginAt("root@example.org", PASSWORD)));
      assertEquals(
          401,
          ui.freshClient().post("/api/auth/login", loginAt("root@example.com", PASSWORD)).status(),
          "the old address no longer signs in");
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
          "noLocalAccount",
          reason(
              sso.put(
                  "/api/session/email",
                  "{\"email\":\"sso@example.com\",\"currentPassword\":\"x\"}")));
    }
  }

  @Test
  void localAccountsNeedMail() {
    Path data = temp.resolve("data");

    try (RunningUi ui = SignInFixture.start(data, github)) {
      SignInFixture.setupThroughAuthentication(ui, idp, github, List.of());
      List<String> order = new ArrayList<>();

      for (JsonNode step : ui.get("/api/setup").json().get("steps")) {
        order.add(step.get("id").asString());
      }

      assertEquals(order.indexOf("authentication") + 1, order.indexOf("smtp"), order.toString());
      assertEquals(
          "mailRequired",
          reason(ui.put("/api/setup/smtp", "{\"enabled\":false}")),
          "no Skip while local accounts are on");
      expect(200, ui.put("/api/setup/login-methods/local", "{\"enabled\":false}"));
      expect(200, ui.put("/api/setup/smtp", "{\"enabled\":false}"));
      assertEquals("done", ui.get("/api/setup").step("smtp"));
      assertEquals(
          "mailRequired",
          reason(ui.put("/api/setup/login-methods/local", "{\"enabled\":true}")),
          "local accounts back on only with mail");
      expect(204, ui.delete("/api/setup/login-methods/local"));
      assertEquals(
          "mailRequired", reason(ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}")));
      SignInFixture.mailOn(ui);
      expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}"));
    }

    // Stored mail off beside local accounts stops the next start, and so do the properties.
    try (RunningUi ui = RunningUi.start(data, github.properties())) {
      ui.bean(SettingRepository.class).put("smtp.enabled", "false");
    }

    assertTrue(
        failedStart(data, github.properties())
            .contains(
                "local accounts are on (from the database), but mail is off (from the"
                    + " database)"));
    Map<String, String> presets = new HashMap<>(github.properties());
    presets.put("ratchet.ui.login.local", "true");
    presets.put("ratchet.ui.smtp.enabled", "false");
    assertTrue(
        failedStart(temp.resolve("other"), presets)
            .contains(
                "local accounts are on (from ratchet.ui.login.local), but mail is off (from"
                    + " ratchet.ui.smtp.enabled)"));
    assertTrue(mail.received().isEmpty());
  }

  /** A start that stops: the messages down its causes. */
  private static String failedStart(Path data, Map<String, String> properties) {
    Throwable thrown =
        assertThrows(RuntimeException.class, () -> RunningUi.start(data, properties).close());
    StringBuilder text = new StringBuilder();

    for (Throwable t = thrown; t != null; t = t.getCause()) {
      text.append(t.getMessage()).append(" | ");
    }

    return text.toString();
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
      expect(201, ui.post("/api/setup/first-account", account("root@example.com")));
      JsonNode view = expect(200, ui.get("/api/setup/smtp")).json();
      assertTrue(view.get("preset").asBoolean());
      assertTrue(view.get("enabled").asBoolean());
      assertEquals("starttls", view.get("security").asString());
      assertEquals("preset", reason(ui.put("/api/setup/smtp", "{\"enabled\":false}")));
      assertEquals(
          "preset",
          reason(ui.put("/api/setup/smtp", mail.settings("starttls", "x", "a@example.com"))));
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
        ui.post(path + "/confirm", code(TestMail.code(mail.last(count, "admin@example.com")))));
  }

  /** Uses the confirmation link of mail number {@code count}, from a signed-out browser. */
  private void confirmLink(RunningUi ui, int count, String to) {
    expect(
        204,
        ui.freshClient()
            .post("/api/auth/email/confirm", token(TestMail.token(mail.last(count, to)))));
  }

  /** A browser with an address of its own (forwarded headers, where a test turns them on). */
  private RunningUi.Browser client(RunningUi ui) {
    return ui.freshClient().header("X-Forwarded-For", "203.0.113." + clients.incrementAndGet());
  }

  /**
   * An unconfirmed address is held from registration on: against another registration and a
   * provider vouching for it. Its owner takes the account over by password reset, which leaves
   * whoever registered it no way in; a reset of a confirmed account keeps its unlock methods.
   */
  @Test
  void theOwnerOfAnUnconfirmedAddressTakesTheAccountOver() {
    Map<String, String> properties = new HashMap<>(github.properties());
    properties.put("server.forward-headers-strategy", "native");

    try (RunningUi ui = RunningUi.start(temp.resolve("data"), properties)) {
      SignInFixture.setupThroughRecovery(ui, idp, github, "open", List.of());
      mailBeforeTheFirstAccount(ui);
      expect(201, ui.post("/api/setup/first-account", account("root@example.com")));
      verificationOff(ui);
      confirmLink(ui, 2, "root@example.com");
      SignInFixture.finishSetup(ui);

      // Someone registers with an address that is not theirs, and adds a way to unlock.
      RunningUi.Browser mallory = client(ui);
      long id =
          expect(201, mallory.post("/api/auth/register", account("victim@example.com")))
              .json()
              .get("id")
              .asLong();
      mail.last(3, "victim@example.com");
      expect(
          204,
          mallory.put(
              "/api/session/passphrase", "{\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}"));
      expect(201, PasskeyFlows.enroll(mallory, new TestAuthenticator(ui.baseUrl()), "mallory"));
      assertEquals(1, count(ui, "SELECT COUNT(*) FROM passkey WHERE user_id = " + id));
      assertEquals(1, count(ui, "SELECT COUNT(*) FROM unlock_passphrase WHERE user_id = " + id));

      // The address is held: no second registration, and a provider vouching for it does not
      // take it or link to the account.
      assertEquals(
          "emailTaken",
          reason(client(ui).post("/api/auth/register", account("Victim@Example.com"))));
      idp.nextUser(FakeOidcProvider.User.of("sso-victim", "victim@example.com", true));
      RunningUi.Browser sso = ui.freshClient();
      assertEquals("/", sso.signIn("corp"));
      JsonNode ssoUser = sso.get("/api/session").json();
      assertFalse(ssoUser.get("id").asLong() == id, "not linked");
      assertTrue(ssoUser.get("email").isNull(), "the held address is not taken");

      // The owner resets the password through the address: the account is theirs alone.
      expect(202, client(ui).post("/api/auth/password-reset", email("victim@example.com")));
      String token = TestMail.token(mail.last(4, "victim@example.com"));
      expect(204, client(ui).post("/api/auth/password-reset/confirm", reset(token, NEW_PASSWORD)));
      mail.last(5, "victim@example.com");
      assertEquals(401, mallory.get("/api/session").status(), "every session ended");
      assertEquals(
          401,
          client(ui).post("/api/auth/login", loginAt("victim@example.com", PASSWORD)).status());
      RunningUi.Browser owner = client(ui);
      JsonNode session =
          expect(200, owner.post("/api/auth/login", loginAt("victim@example.com", NEW_PASSWORD)))
              .json();
      assertEquals(id, session.get("id").asLong());
      assertEquals("victim@example.com", session.get("email").asString());
      assertTrue(session.get("emailVerified").asBoolean(), "the reset confirmed the address");
      assertEquals("victim@example.com", session.get("name").asString());
      assertEquals(0, count(ui, "SELECT COUNT(*) FROM passkey WHERE user_id = " + id));
      assertEquals(0, count(ui, "SELECT COUNT(*) FROM unlock_passphrase WHERE user_id = " + id));
      assertTrue(sso.get("/api/session").json().get("email").isNull());
      List<AuditEvent> resets =
          ui.bean(AuditService.class)
              .find(AuditQuery.builder().action("user.password-reset").userId(id).build());
      assertTrue(
          resets.stream().anyMatch(e -> "true".equals(e.details().get("took-over"))),
          resets.toString());

      // A reset of the now confirmed account keeps its unlock methods.
      expect(
          204,
          owner.put(
              "/api/session/passphrase", "{\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}"));
      expect(202, client(ui).post("/api/auth/password-reset", email("victim@example.com")));
      String again = TestMail.token(mail.last(6, "victim@example.com"));
      expect(204, client(ui).post("/api/auth/password-reset/confirm", reset(again, PASSWORD)));
      assertEquals(1, count(ui, "SELECT COUNT(*) FROM unlock_passphrase WHERE user_id = " + id));
      assertEquals(
          "victim@example.com",
          expect(200, client(ui).post("/api/auth/login", loginAt("victim@example.com", PASSWORD)))
              .json()
              .get("email")
              .asString());
    }
  }

  /**
   * A session whose address must be confirmed says so, and asks for its link again: a new token
   * (the old link stops working), at most once a minute and five links a day, the registration's
   * included; nothing to send once the address is confirmed.
   */
  @Test
  void aSessionThatMustConfirmSaysSoAndGetsItsLinkAgain() {
    try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
      SignInFixture.setupThroughRecovery(ui, idp, github, "open", List.of());
      mailBeforeTheFirstAccount(ui);
      expect(201, ui.post("/api/setup/first-account", account("root@example.com")));
      confirmLink(ui, 2, "root@example.com");
      SignInFixture.finishSetup(ui);
      assertFalse(ui.get("/api/session").json().get("mustConfirmEmail").asBoolean());

      RunningUi.Browser dana = ui.freshClient();
      long id =
          expect(201, dana.post("/api/auth/register", account("dana@example.com")))
              .json()
              .get("id")
              .asLong();
      String first = TestMail.token(mail.last(3, "dana@example.com"));
      assertTrue(dana.get("/api/session").json().get("mustConfirmEmail").asBoolean());
      assertEquals(403, dana.get("/api/clusters").status(), "only the address routes");
      assertEquals("limited", reason(dana.post("/api/session/email/resend", "")), "a minute");

      linksSentEarlier(ui, id, Duration.ofMinutes(2));
      JsonNode sent = expect(202, dana.post("/api/session/email/resend", "")).json();
      assertEquals("dana@example.com", sent.get("pendingEmail").asString());
      mail.last(4, "dana@example.com");
      assertEquals("limited", reason(dana.post("/api/session/email/resend", "")), "a minute");

      for (int n = 5; n <= 7; n++) {
        linksSentEarlier(ui, id, Duration.ofMinutes(2));
        expect(202, dana.post("/api/session/email/resend", ""));
        mail.last(n, "dana@example.com");
      }

      linksSentEarlier(ui, id, Duration.ofMinutes(2));
      assertEquals("limited", reason(dana.post("/api/session/email/resend", "")), "five a day");
      linksSentEarlier(ui, id, Duration.ofDays(1));
      expect(202, dana.post("/api/session/email/resend", ""));
      String latest = TestMail.token(mail.last(8, "dana@example.com"));
      assertEquals(
          "tokenInvalid", reason(ui.freshClient().post("/api/auth/email/confirm", token(first))));
      expect(204, ui.freshClient().post("/api/auth/email/confirm", token(latest)));

      assertFalse(dana.get("/api/session").json().get("mustConfirmEmail").asBoolean());
      assertEquals("nothingToConfirm", reason(dana.post("/api/session/email/resend", "")));
      assertEquals(401, ui.freshClient().post("/api/session/email/resend", "").status());
    }
  }

  /** Moves a user's sent confirmation links back in time, as the link limits count them. */
  private static void linksSentEarlier(RunningUi ui, long id, Duration by) {
    String sql =
        """
        UPDATE audit_event SET occurred_at = occurred_at - :by
        WHERE user_id = :id AND action = 'user.email-confirm-sent'\
        """;
    ui.bean(Database.class).jdbc().sql(sql).param("by", by.toMillis()).param("id", id).update();
  }

  /**
   * The daily clean-up deletes a local account whose address was not confirmed within 7 days only
   * when nobody uses it: never one that signed in again, has a passphrase, is the first account, is
   * confirmed, or is younger.
   */
  @Test
  void unusedUnconfirmedAccountsGoAfterSevenDays() {
    try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
      SignInFixture.setupThroughRecovery(ui, idp, github, "open", List.of());
      mailBeforeTheFirstAccount(ui);
      expect(201, ui.post("/api/setup/first-account", account("root@example.com")));
      verificationOff(ui);
      SignInFixture.finishSetup(ui);
      long first = ui.get("/api/session").json().get("id").asLong();
      long unused = register(ui, "unused@example.com");
      long again = register(ui, "again@example.com");
      long phrase = register(ui, "phrase@example.com");
      long confirmed = register(ui, "confirmed@example.com");
      long young = register(ui, "young@example.com");
      RunningUi.Browser b = ui.freshClient();
      expect(200, b.post("/api/auth/login", loginAt("phrase@example.com", PASSWORD)));
      expect(
          204,
          b.put("/api/session/passphrase", "{\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}"));
      // Mail so far: the SMTP code, then a confirmation link for each account.
      confirmLink(ui, 7, "confirmed@example.com");
      long now = System.currentTimeMillis();
      long old = now - Duration.ofDays(8).toMillis();

      for (long id : List.of(first, unused, phrase, confirmed)) {
        age(ui, id, old, old);
      }

      age(ui, again, old, old + Duration.ofHours(1).toMillis());
      age(ui, young, now - Duration.ofDays(6).toMillis(), now - Duration.ofDays(6).toMillis());

      assertEquals(
          1, ui.bean(EmailAddressService.class).deleteUnusedUnconfirmed(Instant.ofEpochMilli(now)));
      assertEquals(0, count(ui, "SELECT COUNT(*) FROM app_user WHERE id = " + unused));

      for (long kept : List.of(first, again, phrase, confirmed, young)) {
        assertEquals(1, count(ui, "SELECT COUNT(*) FROM app_user WHERE id = " + kept), "" + kept);
      }

      List<AuditEvent> deleted =
          ui.bean(AuditService.class).find(AuditQuery.builder().action("user.delete").build());
      assertEquals(1, deleted.size(), deleted.toString());
      assertEquals(unused, deleted.get(0).userId().orElseThrow());
      assertEquals("unconfirmed", deleted.get(0).details().get("reason"));
      assertEquals(
          0, ui.bean(EmailAddressService.class).deleteUnusedUnconfirmed(Instant.ofEpochMilli(now)));
    }
  }

  private long register(RunningUi ui, String email) {
    return expect(201, client(ui).post("/api/auth/register", account(email)))
        .json()
        .get("id")
        .asLong();
  }

  /** Moves a user's registration and last sign-in back in time. */
  private static void age(RunningUi ui, long id, long createdAt, long lastSignInAt) {
    ui.bean(Database.class)
        .jdbc()
        .sql("UPDATE app_user SET created_at = :created, last_sign_in_at = :last WHERE id = :id")
        .param("created", createdAt)
        .param("last", lastSignInAt)
        .param("id", id)
        .update();
  }

  private static long count(RunningUi ui, String sql) {
    return ui.bean(Database.class).jdbc().sql(sql).query(Long.class).single();
  }

  /** Checks no audit event holds any of the secrets; returns the events as action:outcome. */
  private static List<String> noSecretsInTheAuditLog(RunningUi ui, String... secrets) {
    List<String> actions = new ArrayList<>();

    for (AuditEvent e :
        ui.bean(AuditService.class).find(AuditQuery.builder().limit(1000).build())) {
      actions.add(e.action() + ":" + e.outcome().id());
      String all = e + " " + e.error().orElse("") + " " + e.details();

      for (String s : secrets) {
        assertFalse(all.contains(s) || all.contains(s.replace("-", "")), e + " holds a secret");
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

  private static String account(String email) {
    return "{"
        + (email == null ? "" : "\"email\":\"" + email + "\",")
        + "\"password\":\""
        + PASSWORD
        + "\"}";
  }

  private static String login(String name, String password) {
    return "{\"email\":\"" + name + "@example.com\",\"password\":\"" + password + "\"}";
  }

  private static String loginAt(String email, String password) {
    return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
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
