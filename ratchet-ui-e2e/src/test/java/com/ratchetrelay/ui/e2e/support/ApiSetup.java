package com.ratchetrelay.ui.e2e.support;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Page;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.TestMail;
import java.util.List;
import java.util.Map;

/**
 * Setup through the API, for tests that start after it: local accounts that confirm their address,
 * the provider {@code corp} (OIDC, named "Corp SSO"), mail through the test server, the first
 * account {@link #FIRST} (confirmed), registration by approval, recovery as recommended, a
 * passphrase, then Finish. {@link #run} then marks setup done in the database, as if the first
 * cluster were added; {@link #runToFirstCluster} leaves the first cluster to add, as after Finish.
 * The page ends blank, signed out, with no cookies. It sends {@link #MAILS} mails.
 */
public final class ApiSetup {

  /** The first account's address. */
  public static final String FIRST = "admin@corp.example";

  /** The first account's password. */
  public static final String PASSWORD = "Long-Enough-Password-1";

  /** The first account's passphrase, which unlocks its keys. */
  public static final String PASSPHRASE = "a passphrase long enough";

  /** The mails setup sends: the mail check code, then the first account's link. */
  public static final int MAILS = 2;

  private static final String CLIENT_ID = "ratchet-ui";
  private static final String CLIENT_SECRET = "corp-client-secret-0123456789";

  private ApiSetup() {}

  /**
   * Runs setup, and marks it done as if the first cluster were added.
   *
   * @param page a page of a fresh context
   * @param app the application
   * @param mail the test mail server
   * @param idp the provider {@code corp} signs in with
   */
  public static void run(Page page, RunningApp app, TestMail mail, FakeOidcProvider idp) {
    setUp(page, app, mail, idp, true);
  }

  /**
   * Runs setup through Finish: the first account adds the first cluster next.
   *
   * @param page a page of a fresh context
   * @param app the application
   * @param mail the test mail server
   * @param idp the provider {@code corp} signs in with
   */
  public static void runToFirstCluster(
      Page page, RunningApp app, TestMail mail, FakeOidcProvider idp) {
    setUp(page, app, mail, idp, false);
  }

  private static void setUp(
      Page page, RunningApp app, TestMail mail, FakeOidcProvider idp, boolean done) {
    idp.client(CLIENT_ID, CLIENT_SECRET);
    // Loading the app sets the CSRF cookie.
    page.navigate("/");
    page.waitForLoadState();
    expect(204, AppApi.post(page, "/api/setup/session", Map.of("token", app.setupToken())));
    expect(200, AppApi.put(page, "/api/setup/master-key", Map.of("keyStored", true)));
    expect(201, AppApi.post(page, "/api/setup/login-methods", Map.of("kind", "local")));
    expect(201, AppApi.post(page, "/api/setup/login-methods", corp(idp)));
    expect(200, AppApi.put(page, "/api/setup/authentication", authentication()));
    expect(202, AppApi.put(page, "/api/setup/smtp", smtp(mail)));
    String code = TestMail.code(mail.last(1, FIRST));
    expect(200, AppApi.post(page, "/api/setup/smtp/confirm", Map.of("code", code)));
    Map<String, Object> account = Map.of("email", FIRST, "password", PASSWORD);
    expect(201, AppApi.post(page, "/api/setup/first-account", account));
    String token = TestMail.token(mail.last(MAILS, FIRST));
    expect(204, AppApi.post(page, "/api/auth/email/confirm", Map.of("token", token)));
    expect(200, AppApi.put(page, "/api/setup/registration", Map.of("mode", "approval")));
    expect(200, AppApi.put(page, "/api/setup/recovery", Map.of("clearAdminsByDefault", false)));
    Map<String, Object> passphrase = Map.of("passphrase", PASSPHRASE);
    expect(204, AppApi.put(page, "/api/session/passphrase", passphrase));
    expect(200, AppApi.post(page, "/api/setup/finish", Map.of()));

    if (done) {
      app.update("UPDATE install SET state = 'DONE' WHERE id = 1");
    }

    expect(204, AppApi.post(page, "/api/session/logout", Map.of()));
    page.context().clearCookies();
    // The app loaded above still holds its setup-mode answer: the test loads it afresh.
    page.navigate("about:blank");
  }

  private static Map<String, Object> corp(FakeOidcProvider idp) {
    return Map.of(
        "kind",
        "oidc",
        "slug",
        "corp",
        "name",
        "Corp SSO",
        "issuer",
        idp.issuer(),
        "clientId",
        CLIENT_ID,
        "clientSecret",
        CLIENT_SECRET);
  }

  private static Map<String, Object> authentication() {
    return Map.of("localEmailVerification", true, "allowedDomains", List.of());
  }

  private static Map<String, Object> smtp(TestMail mail) {
    return Map.of(
        "enabled",
        true,
        "host",
        "127.0.0.1",
        "port",
        mail.smtpPort(),
        "security",
        "none",
        "from",
        "ratchet@corp.example",
        "testTo",
        FIRST);
  }

  private static void expect(int status, APIResponse answer) {
    if (answer.status() != status) {
      throw new AssertionError(
          "expected HTTP " + status + ", got " + answer.status() + ": " + answer.text());
    }
  }
}
