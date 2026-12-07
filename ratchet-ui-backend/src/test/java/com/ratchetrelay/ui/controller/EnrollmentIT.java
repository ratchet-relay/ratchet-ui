package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.ClusterFixture.issuedBody;
import static com.ratchetrelay.ui.RunningUi.expect;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.reason;
import static com.ratchetrelay.ui.controller.IssuerApiTest.chain;
import static com.ratchetrelay.ui.controller.IssuerApiTest.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.admin.AclAction;
import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestEnrollments;
import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.service.impl.CertificateUploadServiceImpl;
import com.ratchetrelay.ui.support.Pem;
import com.ratchetrelay.ui.support.SpiffeIds;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * Enrollment against a real server (u5.md section 10, U5b-2): the UI's CSR signed by the real
 * {@code rr_certgen intermediate}; the creator enrolls with a P1363 signature over the challenge
 * and the cluster becomes active; calls over session certificates; a second user enrolling and
 * publishing; a certificate from another client CA refused; an admin whose rule is revoked losing
 * the UI admin at the recheck of the next unlock, over a D enrollment.
 *
 * <p>The tool signs the UI's intermediate with {@link LocalRrd}'s client CA, and the users'
 * certificates are issued under it, so that it is the cluster's anchor. Their ACL rules are granted
 * through {@link LocalRrd}'s admin client. Skipped, with a message, when {@code rrd} is not built
 * or {@code rr_certgen} has no {@code intermediate} command.
 */
public class EnrollmentIT {

  private static final String DOMAIN = SpiffeIds.trustDomain(LocalRrd.CLIENT_ID);
  private static final String PUBLISHER = "spiffe://" + DOMAIN + "/user/pat";
  private static final String DANA = "spiffe://" + DOMAIN + "/user/dana";
  private static final String UNLOCK =
      "{\"method\":\"passphrase\",\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}";

  @TempDir Path temp;

  private LocalRrd rrd;
  private Path caPem;
  private Path caKey;
  private TestIssuerChains.Ca ca;
  private String certgen;

  @BeforeEach
  void startServer() throws Exception {
    Assumptions.assumeTrue(
        LocalRrd.isAvailable(),
        "rrd and rr_certgen are not built: set -Dratchet.server to a "
            + "built server repository (EnrollmentIT skipped)");
    certgen = IssuerIT.certgen();
    Assumptions.assumeTrue(
        IssuerIT.run(List.of(certgen, "--help"), temp).contains("intermediate --csr"),
        "rr_certgen has no intermediate command (older than server 8f60c54):"
            + " EnrollmentIT skipped");
    rrd = LocalRrd.start();
    caPem = rrd.file("tls/clients-ca.pem");
    caKey = rrd.file("ca/clients-ca.key");
    ca = ClusterFixture.clientCa(rrd);
  }

  @AfterEach
  void stopServer() throws Exception {
    if (rrd != null) {
      rrd.close();
    }
  }

  @Test
  void enrollActivateAndUse() throws Exception {
    try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
      // Root is a UI admin through the cluster step on B (LocalRrd's own certificate).
      long b = ClusterFixture.setUpThroughFirstCluster(ui, rrd);
      String bPath = "/api/clusters/" + b;
      expect(201, ui.post(bPath + "/topics", "{\"name\":\"orders.eu\"}"));
      String serverCa = ClusterFixture.read(rrd, "client/server-ca.crt");
      String body = issuedBody("issued", List.of(rrd.address().toString()), serverCa, DOMAIN);
      JsonNode created = expect(201, ui.post("/api/clusters", body)).json();
      long id = created.get("cluster").get("id").asLong();
      String path = "/api/clusters/" + id;
      sign(ui, id, created.get("issuer").get("waiting"));

      // The creator enrolls: the same ID as LocalRrd's admin, under LocalRrd's client CA.
      // Its rule (admin on *) makes the cluster active.
      TestEnrollments.Leaf root = TestEnrollments.leaf(ca, LocalRrd.CLIENT_ID).make();
      JsonNode enrolled = expect(201, TestEnrollments.enroll(ui.browser(), id, root)).json();
      assertTrue(enrolled.get("certificate").get("enrolled").asBoolean());
      assertTrue(enrolled.get("me").get("admin").asBoolean(), enrolled.toString());
      assertEquals("active", expect(200, ui.get(path)).json().get("state").asString());
      assertEquals(1, find(ui, "cluster.activate").size());
      expect(200, ui.get(path + "/groups"));
      JsonNode topics = expect(200, ui.get(path + "/topics")).json().get("topics");
      assertEquals(1, topics.size(), topics.toString());

      // A second user enrolls and publishes over a session certificate.
      ClusterFixture.grant(rrd, PUBLISHER, "orders.*", AclAction.PUBLISH);
      RunningUi.Browser pat = ClusterFixture.user(ui, "pat");
      JsonNode me =
          expect(201, TestEnrollments.enroll(pat, id, TestEnrollments.leaf(ca, PUBLISHER).make()))
              .json()
              .get("me");
      assertFalse(me.get("admin").asBoolean());
      assertEquals("orders.*", me.get("publish").get(0).asString());
      expect(201, pat.post(path + "/topics/orders.eu/messages", "{\"value\":\"x\"}"));

      // A certificate from another client CA: not under this cluster's.
      TestEnrollments.Leaf stranger =
          TestEnrollments.leaf(
                  TestIssuerChains.clientCa("stranger", Duration.ofDays(10)), PUBLISHER)
              .make();
      reason(400, "untrusted-certificate", TestEnrollments.enroll(pat, id, stranger));
      // LocalRrd's certificate under its other client CA: not under the anchor.
      String otherCertificate = ClusterFixture.read(rrd, "client/stranger.crt");
      byte[] otherKey =
          Pem.blocks(ClusterFixture.read(rrd, "client/stranger.key"), "key").get(0).der();
      RunningUi.Reply other =
          TestEnrollments.enroll(
              pat, id, otherCertificate, CertificateUploadServiceImpl.pkcs8(otherKey));
      reason(400, "untrusted-certificate", other);

      // An admin on * through a rule: a UI admin. Revoked, the recheck at the next
      // unlock (over the D enrollment) ends it without any other call.
      ClusterFixture.grant(rrd, DANA, "*", AclAction.ADMIN);
      RunningUi.Browser dana = ClusterFixture.user(ui, "dana");
      assertTrue(
          expect(201, TestEnrollments.enroll(dana, id, TestEnrollments.leaf(ca, DANA).make()))
              .json()
              .get("me")
              .get("admin")
              .asBoolean());
      expect(200, dana.get("/api/admin/settings"));
      ClusterFixture.revoke(rrd, DANA, "*", AclAction.ADMIN);
      expect(204, dana.post("/api/session/lock", ""));
      expect(200, dana.post("/api/session/unlock", UNLOCK));
      assertEquals(403, dana.get("/api/admin/settings").status(), "found at the recheck");
      assertTrue(
          find(ui, "certificate.admin-changed").stream()
              .anyMatch(
                  e -> e.outcome() == AuditOutcome.OK && DANA.equals(e.principal().orElse(null))));
      assertFalse(expect(200, dana.get(path + "/me")).json().get("admin").asBoolean());
    }
  }

  /**
   * The operator's side: signs the waiting CSR with {@code rr_certgen intermediate} and {@link
   * LocalRrd}'s client CA, running the command the UI gives, then uploads the chain.
   */
  private void sign(RunningUi ui, long id, JsonNode waiting) throws Exception {
    Path operator = Files.createDirectories(temp.resolve("operator"));
    Files.writeString(
        operator.resolve(waiting.get("csrFile").asString()), waiting.get("csr").asString());
    Path conf = operator.resolve("rr.conf");
    Files.writeString(conf, "[server]\npeer_tls_ca = " + rrd.file("tls/nodes-ca.pem") + "\n");
    List<String> command =
        new ArrayList<>(Arrays.asList(waiting.get("command").asString().split(" ")));
    command.set(0, certgen);
    command.addAll(
        List.of(
            "--ca-cert=" + caPem,
            "--ca-key=" + caKey,
            "--config=" + conf,
            "--days=1",
            "--out-dir=" + operator));
    IssuerIT.run(command, operator);
    String pem = Files.readString(operator.resolve(waiting.get("chainFile").asString()));
    expect(200, ui.put("/api/clusters/" + id + "/issuer", chain(pem)));
  }
}
