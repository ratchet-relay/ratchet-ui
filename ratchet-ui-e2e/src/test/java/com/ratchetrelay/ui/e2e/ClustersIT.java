package com.ratchetrelay.ui.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.TestMail;
import com.ratchetrelay.ui.e2e.page.AuthPage;
import com.ratchetrelay.ui.e2e.page.ClusterViewPage;
import com.ratchetrelay.ui.e2e.page.ClustersPage;
import com.ratchetrelay.ui.e2e.page.LockPage;
import com.ratchetrelay.ui.e2e.support.ApiSetup;
import com.ratchetrelay.ui.e2e.support.AppApi;
import com.ratchetrelay.ui.e2e.support.Chromium;
import com.ratchetrelay.ui.e2e.support.Operator;
import com.ratchetrelay.ui.e2e.support.RunningApp;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Clusters in uploaded mode against a real server ({@link LocalRrd}) with three topics, after setup
 * through Finish: the first account adds the first cluster with its certificate, which proves admin
 * on {@code *} and makes it a UI admin, and reads its overview, nodes, settings, every topic, a
 * topic's sample message and every ACL record; a second user finds it in the directory, connects
 * with their own certificate ({@link LocalRrd#PEER_ID}, no rights), finds the cluster's pages empty
 * with a quiet line each, is granted admin on {@code orders.*} and sees only those topics and the
 * scoped ACL view, then replaces the certificate with one that may only publish to one topic, and
 * sees that topic without its sample message.
 */
class ClustersIT {

  private static final String SECOND = "dana@corp.example";
  private static final String SECOND_PASSWORD = "Another-Long-Password-2";
  private static final String SECOND_PASSPHRASE = "another passphrase long enough";
  private static final String APPROVE = "UPDATE app_user SET state = 'active' WHERE email = ?";
  private static final String ORDER = "{\"orderId\": \"EU-20391\", \"total\": 129.90}";
  private static final String PUBLISHER_ID = "spiffe://example.org/sdk/publisher";
  private static final String TOPICS = "Topics you can see";
  private static final String LAST = "Sample message";

  @RegisterExtension static final RunningApp APP = new RunningApp();

  @RegisterExtension static final Chromium CHROMIUM = new Chromium(APP);

  private static TestMail mail;
  private static FakeOidcProvider idp;
  private static LocalRrd rrd;
  private static Path certificates;
  private static Operator.ClientCertificate publisher;

  @BeforeAll
  static void startServers() throws Exception {
    Assumptions.assumeTrue(
        LocalRrd.isAvailable(),
        "rrd and rr_certgen are not built: set -Dratchet.server to a built server repository");
    mail = TestMail.start();
    idp = FakeOidcProvider.start();
    rrd = LocalRrd.start();
    Operator.grantAdmin(rrd, LocalRrd.CLIENT_ID);
    Operator.topic(rrd, "orders.eu.created", ORDER);
    Operator.topic(rrd, "orders.us.created", null);
    Operator.topic(rrd, "payments.ledger", null);
    certificates = Files.createTempDirectory("ratchet-e2e-certificates");
    publisher = Operator.clientCertificate(rrd, PUBLISHER_ID, certificates);
    Operator.grant(rrd, PUBLISHER_ID, "orders.eu.created", AclAction.PUBLISH);
  }

  @AfterAll
  static void stopServers() throws Exception {
    if (rrd != null) {
      rrd.close();
      mail.close();
      idp.close();
    }

    if (certificates != null) {
      deleteAll(certificates);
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
    readsAsAdmin(page, clusters);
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
    clusters.link("Open prod").click();
    ClusterViewPage view = new ClusterViewPage(page);
    assertThat(view.heading("Overview")).isVisible();
    assertThat(view.section("Nodes")).containsText("Your certificate cannot read nodes here.");
    assertThat(view.section("Groups"))
        .containsText("Your certificate cannot read data groups here.");
    assertThat(view.access("prod")).containsText(LocalRrd.PEER_ID);
    assertThat(view.access("prod")).containsText("Your certificate has no rights here");
    readsAsTopicAdmin(page, view);
    view.access("prod").getByRole(AriaRole.LINK).click();
    clusters.tab("About").click();
    assertThat(clusters.text("What the UI stores. Nothing here needs a certificate.")).isVisible();
    assertThat(clusters.button("Edit")).isHidden();

    clusters.tab("Your certificate").click();
    clusters.upload("Certificate (PEM)", publisher.certificate());
    clusters.upload("Private key (PKCS#8 PEM)", publisher.key());
    clusters.button("Upload and check").click();
    assertThat(clusters.text("Certificate replaced")).isVisible();
    // The chosen cluster's access box shows it too.
    assertThat(clusters.tabPanel("Your certificate")).containsText(PUBLISHER_ID);

    Locator menu = clusters.openSwitcher();
    assertThat(menu).containsText("prod");
    assertThat(menu).containsText("Valid until");
    menu.getByRole(AriaRole.MENUITEM).filter(prod()).click();
    readsAsPublisher(view);
  }

  /**
   * The admin opens the cluster from the switcher: its overview shows the one node with its health,
   * the default group and the admin's rights; Nodes and Cluster settings read the same cluster.
   */
  private static void readsAsAdmin(Page page, ClustersPage clusters) {
    clusters.open("/clusters");
    clusters.openSwitcher().getByRole(AriaRole.MENUITEM).filter(prod()).click();
    ClusterViewPage view = new ClusterViewPage(page);

    assertThat(view.heading("Overview")).isVisible();
    assertThat(view.section("Nodes")).containsText("1 of 1 nodes OK");
    assertThat(view.section("Nodes")).containsText(rrd.address().toString());
    assertThat(view.section("Nodes")).containsText("Seed");
    assertThat(view.section("Groups")).containsText("default");
    assertThat(view.section("Your rights")).containsText(LocalRrd.CLIENT_ID);
    assertThat(view.access("prod")).containsText("Admin on *");

    view.go("Nodes");
    assertThat(view.heading("Nodes")).isVisible();
    assertThat(view.section("Members")).containsText("1 voting · 0 read-only");
    view.go("Cluster settings");
    assertThat(view.section("Settings")).containsText("Max frame size");

    view.go("Topics");
    assertThat(view.section(TOPICS)).containsText("3 topics.");
    assertThat(view.section(TOPICS)).containsText("payments.ledger");
    view.section(TOPICS).getByRole(AriaRole.LINK, name("orders.eu.created")).click();
    assertThat(view.heading("orders.eu.created")).isVisible();
    assertThat(view.section("Your rights")).containsText("consume");
    assertThat(view.section(LAST)).containsText(ORDER);
    assertThat(view.section("ACL records for this topic")).containsText(LocalRrd.CLIENT_ID);
    view.go("ACLs");
    assertThat(page.getByText("View: All records")).isVisible();
    assertThat(view.section("Records")).containsText(PUBLISHER_ID);
  }

  /**
   * The second user, granted admin on {@code orders.*} while on the cluster's overview, reads their
   * rights again from the access box: Topics lists only the two {@code orders} topics, and ACLs
   * shows the records those topics cover.
   */
  private static void readsAsTopicAdmin(Page page, ClusterViewPage view) {
    Operator.grant(rrd, LocalRrd.PEER_ID, "orders.*", AclAction.ADMIN);
    view.access("prod").getByRole(AriaRole.BUTTON, name("Read your rights again")).click();
    assertThat(view.access("prod")).containsText("Topics: orders.*");

    view.go("Topics");
    assertThat(view.section(TOPICS)).containsText("2 topics.");
    assertThat(view.section(TOPICS)).containsText("orders.eu.created");
    assertThat(view.section(TOPICS)).containsText("orders.us.created");
    assertThat(view.section(TOPICS)).not().containsText("payments.ledger");
    view.go("ACLs");
    assertThat(view.section("Records")).containsText("orders.*");
    assertThat(page.getByText("View: Records your topics cover")).isVisible();
    view.go("Overview");
  }

  /**
   * The certificate that may only publish to {@code orders.eu.created} sees that one topic, and its
   * page says the sample message stays hidden, with nothing read.
   */
  private static void readsAsPublisher(ClusterViewPage view) {
    assertThat(view.access("prod")).containsText(PUBLISHER_ID);
    assertThat(view.access("prod")).containsText("Topics: orders.eu.created");
    view.go("Topics");
    assertThat(view.section(TOPICS)).containsText("1 topic.");
    view.section(TOPICS).getByRole(AriaRole.LINK, name("orders.eu.created")).click();
    assertThat(view.heading("orders.eu.created")).isVisible();
    assertThat(view.section("Your rights")).containsText("publish");
    assertThat(view.section(LAST))
        .containsText("Your certificate cannot consume this topic, so its messages stay hidden.");
    assertThat(view.section(LAST)).not().containsText(ORDER);
  }

  private static Locator.GetByRoleOptions name(String name) {
    return new Locator.GetByRoleOptions().setName(name).setExact(true);
  }

  private static void deleteAll(Path dir) throws IOException {
    try (Stream<Path> files = Files.list(dir)) {
      for (Path f : files.toList()) {
        Files.delete(f);
      }
    }

    Files.delete(dir);
  }

  private static Locator.FilterOptions prod() {
    return new Locator.FilterOptions().setHasText("prod");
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

  private static void expect(int status, APIResponse answer) {
    if (answer.status() != status) {
      throw new AssertionError(
          "expected HTTP " + status + ", got " + answer.status() + ": " + answer.text());
    }
  }
}
