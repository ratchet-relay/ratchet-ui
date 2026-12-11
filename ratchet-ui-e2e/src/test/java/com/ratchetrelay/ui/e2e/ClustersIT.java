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
import java.util.regex.Pattern;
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
 * topic's sample message and every ACL record, then creates and drops a topic and shortens a
 * topic's retention through the remove-data dialog; a second user finds it in the directory,
 * connects with their own certificate ({@link LocalRrd#PEER_ID}, no rights), finds the cluster's
 * pages empty with a quiet line each, is granted admin on {@code orders.*}, sees only those topics
 * and the scoped ACL view, creates a topic under {@code orders.*} and is refused one outside it,
 * then replaces the certificate with one that may only publish to one topic, and sees that topic
 * without its sample message or Create topic.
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
  private static final String RETURNS = "orders.eu.returns";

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
    writesAsAdmin(new ClusterViewPage(page));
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
    assertThat(view.section("Resources")).containsText("No access");
    assertThat(view.section("Health")).containsText("No access");
    assertThat(view.section("Leadership"))
        .containsText("Your certificate cannot read the cluster's health here.");
    assertThat(view.access("prod")).containsText(LocalRrd.PEER_ID);
    assertThat(view.access("prod")).containsText("Your certificate has no rights here");
    readsAsTopicAdmin(page, view);
    createsAsTopicAdmin(view);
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
   * The admin opens the cluster from the switcher: its overview says the cluster is OK with no node
   * or group in trouble, counts the one node, the groups and the topics, and shows the admin's
   * rights; the Nodes count opens the list, where choosing the node shows its details, its own
   * health report and its groups, and a group opens in Groups with its leader; Cluster settings
   * reads the same cluster.
   */
  private static void readsAsAdmin(Page page, ClustersPage clusters) {
    clusters.open("/clusters");
    clusters.openSwitcher().getByRole(AriaRole.MENUITEM).filter(prod()).click();
    ClusterViewPage view = new ClusterViewPage(page);

    assertThat(view.heading("Overview")).isVisible();
    String address = rrd.address().toString();
    Locator resources = view.section("Resources");
    assertThat(resources.getByRole(AriaRole.LINK, name("Topics That your certificate can see 3")))
        .isVisible();
    Locator health = view.section("Health");
    assertThat(health.getByRole(AriaRole.LINK, name("Nodes not OK 0 of 1"))).isVisible();
    assertThat(health.getByRole(AriaRole.LINK, name("Cluster group OK"))).isVisible();
    assertThat(health.getByRole(AriaRole.LINK, name("Degraded data groups 0 of 1"))).isVisible();
    assertThat(view.access("prod")).containsText(LocalRrd.CLIENT_ID);
    assertThat(view.access("prod")).containsText("Admin on *");
    Locator attention =
        page.getByRole(
            AriaRole.REGION,
            new Page.GetByRoleOptions().setName(Pattern.compile("^Needs attention")));
    assertThat(attention).containsText("With 1 voting node, no group keeps working if one fails");
    assertThat(attention).containsText("Checked 1 node, 2 groups, 3 topics");
    assertThat(view.section("Leadership")).containsText("With one node, " + address + " leads");
    assertThat(view.section("Data by group")).isVisible();

    resources
        .getByRole(
            AriaRole.LINK,
            new Locator.GetByRoleOptions()
                .setName(Pattern.compile("^Nodes 1 voting · 0 read-only")))
        .click();
    assertThat(view.heading("Nodes")).isVisible();
    assertThat(view.section("Nodes")).containsText("1 node · 1 voting · 0 read-only");
    assertThat(view.section("Nodes")).containsText("Seed");
    view.section("Nodes").getByRole(AriaRole.ROW).filter(hasText(address)).click();
    Locator node = view.section("Node " + address);
    assertThat(node).containsText("Voting member");
    node.getByRole(AriaRole.TAB, new Locator.GetByRoleOptions().setName("Health")).click();
    assertThat(node).containsText("The node gave no reason.");
    node.getByRole(AriaRole.TAB, new Locator.GetByRoleOptions().setName("Groups")).click();
    assertThat(view.section("Groups")).containsText("Leader");
    view.section("Groups").getByRole(AriaRole.ROW).filter(hasText("default")).first().click();
    assertThat(view.heading("Groups")).isVisible();
    assertThat(view.section("Group default")).containsText(address);

    view.go("Cluster settings");
    assertThat(view.section("Settings")).containsText("Max frame size");

    view.go("Topics");
    assertThat(view.section(TOPICS)).containsText("3 topics.");
    assertThat(view.section(TOPICS)).containsText("payments.ledger");
    view.section(TOPICS).getByRole(AriaRole.ROW).filter(hasText("orders.eu.created")).click();
    assertThat(view.heading("orders.eu.created")).isVisible();
    assertThat(view.section("Details")).containsText("consume");
    assertThat(view.section(LAST)).containsText(ORDER);
    assertThat(view.section("ACL records for this topic")).containsText(LocalRrd.CLIENT_ID);
    view.go("ACLs");
    assertThat(page.getByText("View: All records")).isVisible();
    assertThat(view.section("Records")).containsText(PUBLISHER_ID);
  }

  /**
   * The admin creates {@code orders.eu.returns} and drops it again with its name typed, then has
   * {@code orders.eu.created}, kept forever, keep messages for one hour: a reduction, which the
   * remove-data dialog confirms (the one message is younger, so it stays).
   */
  private static void writesAsAdmin(ClusterViewPage view) {
    view.go("Topics");
    view.button("Create topic").click();
    view.dialog("Create topic").getByLabel("Name").fill(RETURNS);
    view.dialog("Create topic").getByRole(AriaRole.BUTTON, name("Create topic")).click();
    assertThat(view.text(RETURNS + " on prod.")).isVisible();
    assertThat(view.heading(RETURNS)).isVisible();

    view.button("Drop this topic").click();
    Locator drop = view.confirm("Drop " + RETURNS + "?");
    assertThat(drop).containsText("ACL records naming it exactly");
    drop.getByLabel("Type " + RETURNS + " to confirm").fill(RETURNS);
    drop.getByRole(AriaRole.BUTTON, name("Drop topic")).click();
    assertThat(view.text("Topic dropped")).isVisible();
    assertThat(view.heading("Topics")).isVisible();
    assertThat(view.section(TOPICS)).containsText("3 topics.");

    view.section(TOPICS).getByRole(AriaRole.ROW).filter(hasText("orders.eu.created")).click();
    // The test server keeps messages forever by default.
    Locator settings = view.section("Settings");
    assertThat(settings).containsText("Now Forever.");
    settings
        .getByLabel("Retention", new Locator.GetByLabelOptions().setExact(true))
        .selectOption("time");
    settings.getByLabel("Keep messages for").fill("1");
    settings.getByLabel("Retention unit").selectOption("hours");
    settings.getByRole(AriaRole.BUTTON, name("Preview change")).click();
    assertThat(settings).containsText("Forever → 1 hour");
    settings.getByRole(AriaRole.BUTTON, name("Apply")).click();
    view.confirm("Remove data from orders.eu.created?")
        .getByRole(AriaRole.BUTTON, name("Apply and remove data"))
        .click();
    assertThat(view.text("Settings saved")).isVisible();
    assertThat(settings).containsText("Now 1 hour.");
  }

  /**
   * The topic admin of {@code orders.*} creates {@code orders.us.returns}; a name outside the
   * pattern comes back refused in the dialog.
   */
  private static void createsAsTopicAdmin(ClusterViewPage view) {
    view.go("Topics");
    view.button("Create topic").click();
    Locator create = view.dialog("Create topic");
    assertThat(create).containsText("You can create topics under orders.*");
    create.getByLabel("Name").fill("payments.refunds");
    create.getByRole(AriaRole.BUTTON, name("Create topic")).click();
    assertThat(create).containsText("Your certificate may not do this");
    create.getByLabel("Name").fill("orders.us.returns");
    create.getByRole(AriaRole.BUTTON, name("Create topic")).click();
    assertThat(view.heading("orders.us.returns")).isVisible();
    view.go("Overview");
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
    assertThat(view.button("Create topic")).isHidden();
    view.section(TOPICS).getByRole(AriaRole.ROW).filter(hasText("orders.eu.created")).click();
    assertThat(view.heading("orders.eu.created")).isVisible();
    assertThat(view.section("Details")).containsText("publish");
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

  private static Locator.FilterOptions hasText(String text) {
    return new Locator.FilterOptions().setHasText(text);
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
