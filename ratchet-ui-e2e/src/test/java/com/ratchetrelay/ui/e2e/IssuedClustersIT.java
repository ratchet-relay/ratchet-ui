package com.ratchetrelay.ui.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Download;
import com.microsoft.playwright.Page;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.TestMail;
import com.ratchetrelay.ui.e2e.page.AuthPage;
import com.ratchetrelay.ui.e2e.page.ClustersPage;
import com.ratchetrelay.ui.e2e.page.LockPage;
import com.ratchetrelay.ui.e2e.support.ApiSetup;
import com.ratchetrelay.ui.e2e.support.Chromium;
import com.ratchetrelay.ui.e2e.support.Operator;
import com.ratchetrelay.ui.e2e.support.RunningApp;
import java.net.URI;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;

/**
 * The first cluster in issued mode (D) against a real server ({@link LocalRrd}), after setup
 * through Finish: the first account connects to it with "The UI issues it", downloads the CSR,
 * signs it with the real {@code rr_certgen intermediate} running the command the page shows,
 * uploads the chain, then enrolls with {@link LocalRrd}'s admin certificate, its key signing in the
 * browser. The cluster turns active and the account becomes a UI admin.
 */
class IssuedClustersIT {

  /** The trust domain of LocalRrd's client IDs. */
  private static final String DOMAIN = URI.create(LocalRrd.CLIENT_ID).getHost();

  @RegisterExtension static final RunningApp APP = new RunningApp();

  @RegisterExtension static final Chromium CHROMIUM = new Chromium(APP);

  @TempDir static Path temp;

  private static TestMail mail;
  private static FakeOidcProvider idp;
  private static LocalRrd rrd;

  @BeforeAll
  static void startServers() throws Exception {
    Assumptions.assumeTrue(
        LocalRrd.isAvailable(),
        "rrd and rr_certgen are not built: set -Dratchet.server to a built server repository");
    Assumptions.assumeTrue(
        Operator.signsIntermediates(temp),
        "rr_certgen has no intermediate command (older than server 8f60c54)");
    mail = TestMail.start();
    idp = FakeOidcProvider.start();
    rrd = LocalRrd.start();
    // The rule that proves the first account admin on * when it enrolls (only a real rule counts).
    Operator.grantAdmin(rrd, LocalRrd.CLIENT_ID);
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
  void theFirstAccountConnectsAnIssuedClusterSignsItsCsrAndEnrolls() {
    Page page = CHROMIUM.page();
    ApiSetup.runToFirstCluster(page, APP, mail, idp);
    signIn(page);
    ClustersPage clusters = new ClustersPage(page);

    clusters.open("/clusters/add");
    clusters.fill("Name", "prod");
    clusters.fill("Node address", rrd.address().toString());
    clusters.upload("Server CA (PEM)", rrd.file("client/server-ca.crt"));
    clusters.radio("The UI issues it").click();
    clusters.fill("Trust domain", DOMAIN);
    clusters.button("Create key and CSR").click();

    assertThat(clusters.text("prod is pending: its key and CSR are made")).isVisible();
    assertThat(clusters.section("Certificate signing request")).isVisible();
    assertThat(clusters.text("prod is pending")).isVisible();

    // The operator's side: the CSR downloaded, signed with the command the page shows.
    Path operator = temp.resolve("operator");
    Download csr = page.waitForDownload(() -> clusters.button("Download CSR").click());
    csr.saveAs(operator.resolve(csr.suggestedFilename()));
    String command = clusters.signingCommand().textContent();
    assertTrue(command.contains("--csr=" + csr.suggestedFilename()), command);
    assertTrue(command.contains("--domain=" + DOMAIN), command);
    Path chain = Operator.sign(rrd, command, operator);

    clusters.upload("Signed chain (PEM)", chain);
    clusters.button("Upload chain").click();
    assertThat(clusters.text("Chain uploaded")).isVisible();
    assertThat(clusters.section("Enroll")).isVisible();

    clusters.upload("Certificate (PEM)", rrd.file("client/client.crt"));
    clusters.upload("Private key (PKCS#8 PEM)", rrd.file("client/client.key"));
    clusters.button("Enroll").click();

    assertThat(clusters.text("prod is active")).isVisible();
    assertThat(clusters.navigationSection("Admin")).isVisible();
    assertThat(clusters.text(LocalRrd.CLIENT_ID)).isVisible();
    assertThat(clusters.section("Enroll again")).isVisible();
    assertThat(clusters.text("prod is pending")).isHidden();
  }

  /** Signs the first account in by password and unlocks at the unlock step. */
  private static void signIn(Page page) {
    page.navigate("/#/sign-in");
    new AuthPage(page).signIn(ApiSetup.FIRST, ApiSetup.PASSWORD);
    LockPage lock = new LockPage(page);
    assertThat(lock.unlockStep()).isVisible();
    lock.unlockStepWithPassphrase(ApiSetup.PASSPHRASE);
    assertThat(new AuthPage(page).mainNavigation()).isVisible();
  }
}
