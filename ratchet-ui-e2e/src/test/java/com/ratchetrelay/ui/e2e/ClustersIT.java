package com.ratchetrelay.ui.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.client.admin.AclChange;
import com.ratchetrelay.client.admin.Acls;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.TestMail;
import com.ratchetrelay.ui.e2e.page.AuthPage;
import com.ratchetrelay.ui.e2e.page.ClustersPage;
import com.ratchetrelay.ui.e2e.page.LockPage;
import com.ratchetrelay.ui.e2e.support.ApiSetup;
import com.ratchetrelay.ui.e2e.support.AppApi;
import com.ratchetrelay.ui.e2e.support.Chromium;
import com.ratchetrelay.ui.e2e.support.RunningApp;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Clusters in uploaded mode against a real server ({@link LocalRrd}), after setup through Finish:
 * the first account adds the first cluster with its certificate, which proves admin on {@code *}
 * and makes it a UI admin; a second user finds it in the directory, connects with their own
 * certificate ({@link LocalRrd#PEER_ID}, no rights), then replaces it.
 */
class ClustersIT {

  private static final String SECOND = "dana@corp.example";
  private static final String SECOND_PASSWORD = "Another-Long-Password-2";
  private static final String SECOND_PASSPHRASE = "another passphrase long enough";
  private static final String APPROVE = "UPDATE app_user SET state = 'active' WHERE email = ?";

  @RegisterExtension static final RunningApp APP = new RunningApp();

  @RegisterExtension static final Chromium CHROMIUM = new Chromium(APP);

  private static TestMail mail;
  private static FakeOidcProvider idp;
  private static LocalRrd rrd;

  @BeforeAll
  static void startServers() throws Exception {
    Assumptions.assumeTrue(
        LocalRrd.isAvailable(),
        "rrd and rr_certgen are not built: set -Dratchet.server to a built server repository");
    mail = TestMail.start();
    idp = FakeOidcProvider.start();
    rrd = LocalRrd.start();
    grantAdmin(LocalRrd.CLIENT_ID);
  }

  @AfterAll
  static void stopServers() throws Exception {
    if (rrd != null) {
      rrd.close();
      mail.close();
      idp.close();
    }
  }

  @Test
  void theFirstAccountAddsAClusterAndAnotherUserConnectsThenReplaces() {
    Page page = CHROMIUM.page();
    ApiSetup.runToFirstCluster(page, APP, mail, idp);
    registerSecondUser(page);
    ClustersPage clusters = new ClustersPage(page);

    signIn(page, ApiSetup.FIRST, ApiSetup.PASSWORD, ApiSetup.PASSPHRASE);
    assertThat(page.getByText("Connect to your first cluster")).isVisible();
    clusters.open("/clusters/add");
    clusters.fill("Name", "prod");
    clusters.fill("Node address", rrd.address().toString());
    clusters.upload("Server CA (PEM)", rrd.file("client/server-ca.crt"));
    clusters.upload("Certificate (PEM)", rrd.file("client/client.crt"));
    clusters.upload("Private key (PKCS#8 PEM)", rrd.file("client/client.key"));
    clusters.button("Connect").click();

    assertThat(clusters.text("Connected to prod. You are now an admin of Ratchet UI.")).isVisible();
    assertThat(clusters.heading("prod")).isVisible();
    assertThat(clusters.button("Edit")).isVisible();
    signOut(page);

    signIn(page, SECOND, SECOND_PASSWORD, SECOND_PASSPHRASE);
    clusters.open("/clusters");
    assertThat(clusters.row("prod")).containsText("Not connected");
    clusters.link("Add your certificate for prod").click();
    clusters.upload("Certificate (PEM)", rrd.file("client/peer.crt"));
    clusters.upload("Private key (PKCS#8 PEM)", rrd.file("client/peer.key"));
    clusters.button("Add certificate").click();

    assertThat(clusters.text("Certificate added")).isVisible();
    assertThat(clusters.text(LocalRrd.PEER_ID)).isVisible();
    assertThat(clusters.link("Open prod")).isVisible();
    clusters.tab("About").click();
    assertThat(clusters.text("What the UI stores. Nothing here needs a certificate.")).isVisible();
    assertThat(clusters.button("Edit")).isHidden();

    clusters.tab("Your certificate").click();
    clusters.upload("Certificate (PEM)", rrd.file("client/peer.crt"));
    clusters.upload("Private key (PKCS#8 PEM)", rrd.file("client/peer.key"));
    clusters.button("Upload and check").click();
    assertThat(clusters.text("Certificate replaced")).isVisible();

    Locator menu = clusters.openSwitcher();
    assertThat(menu).containsText("prod");
    assertThat(menu).containsText("Valid until");
  }

  /** Signs in by password and unlocks at the unlock step. */
  private static void signIn(Page page, String email, String password, String passphrase) {
    page.navigate("/#/sign-in");
    new AuthPage(page).signIn(email, password);
    LockPage lock = new LockPage(page);
    assertThat(lock.unlockStep()).isVisible();
    lock.unlockStepWithPassphrase(passphrase);
    assertThat(new AuthPage(page).mainNavigation()).isVisible();
  }

  private static void signOut(Page page) {
    expect(204, AppApi.post(page, "/api/session/logout", Map.of()));
    page.context().clearCookies();
    page.navigate("about:blank");
  }

  /**
   * Registers {@link #SECOND} through the API, confirms the address by its mail, approves it in the
   * database (approving needs a UI admin, which comes only with the first cluster), and sets the
   * passphrase. Ends signed out.
   */
  private static void registerSecondUser(Page page) {
    page.navigate("/");
    page.waitForLoadState();
    Map<String, Object> account = Map.of("email", SECOND, "password", SECOND_PASSWORD);
    expect(201, AppApi.post(page, "/api/auth/register", account));
    String token = TestMail.token(mail.last(ApiSetup.MAILS + 1, SECOND));
    expect(204, AppApi.post(page, "/api/auth/email/confirm", Map.of("token", token)));
    assertEquals(1, APP.update(APPROVE, SECOND));
    AppApi.post(page, "/api/session/logout", Map.of());
    page.context().clearCookies();
    page.navigate("/");
    page.waitForLoadState();
    expect(200, AppApi.post(page, "/api/auth/login", account));
    Map<String, Object> passphrase = Map.of("passphrase", SECOND_PASSPHRASE);
    expect(204, AppApi.put(page, "/api/session/passphrase", passphrase));
    signOut(page);
  }

  /** Grants admin on {@code *} to a principal, as the server's bootstrap admin. */
  private static void grantAdmin(String principal) {
    try (RatchetClient admin =
        RatchetClient.builder().node(rrd.address().toString()).tls(rrd.clientTls()).build()) {
      Acls acls = admin.admin().acls();
      acls.change(AclChange.from(acls.list()).grant(principal, "*", AclAction.values()));
    }
  }

  private static void expect(int status, APIResponse answer) {
    if (answer.status() != status) {
      throw new AssertionError(
          "expected HTTP " + status + ", got " + answer.status() + ": " + answer.text());
    }
  }
}
