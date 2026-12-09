package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.rule;
import static com.ratchetrelay.ui.controller.IssuerApiTest.chain;
import static com.ratchetrelay.ui.controller.IssuerApiTest.count;
import static com.ratchetrelay.ui.controller.IssuerApiTest.find;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.FakeCluster;
import com.ratchetrelay.ui.FakeClusterSource;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.TestEnrollments;
import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.config.SessionCertificates;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.certificate.SessionCertificate;
import java.nio.file.Path;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The cluster step in mode {@code issued} through the whole app (r5.md, R5b): after setup mode, the
 * first account adds a pending cluster through {@code POST /api/clusters}, uploads the signed chain
 * and enrolls through the cluster routes, across restarts with no setup token; the enrollment that
 * activates the cluster finishes setup in its transaction ({@code setup.first-cluster}), {@code
 * not-admin} leaves the first cluster waiting, a pending cluster can be removed for mode {@code
 * uploaded}, and a pending one left when B ends the wait stays. The same against a server is in
 * {@code ClusterStepIssuedIT}.
 */
public class ClusterStepIssuedTest {

  private static final String ROOT = "spiffe://example.org/user/root";
  private static final TestIssuerChains.Ca CLIENT_CA =
      TestIssuerChains.clientCa("clients-ca", Duration.ofDays(400));
  private static final String SERVER_CA =
      TestCertificates.pem(
          List.of(
              TestCertificates.ec("spiffe://example.org/user/x")
                  .signedByCa()
                  .make()
                  .chain()
                  .get(1)));
  private static final String CLUSTERS = "/api/clusters";
  private static final String LOGIN =
      "{\"email\":\"root@example.com\",\"password\":\"" + ClusterFixture.PASSWORD + "\"}";
  private static final String UNLOCK =
      "{\"method\":\"passphrase\",\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}";

  @TempDir Path temp;

  @Test
  void theWholeStepAcrossRestarts() {
    Path data = temp.resolve("data");
    long root;
    long id;

    try (RunningUi ui = start(data)) {
      root = ClusterFixture.setUpThroughFirstAccount(ui);
      ClusterFixture.endSetupMode(ui);

      // The pending cluster, its key and CSR.
      JsonNode added = expect(201, ui.post(CLUSTERS, issuedBody("prod"))).json();
      assertEquals("pending", added.get("cluster").get("state").asString());
      JsonNode waiting = added.get("issuer").get("waiting");
      assertTrue(waiting.get("csr").asString().contains("CERTIFICATE REQUEST"));
      assertTrue(
          waiting.get("command").asString().contains("--domain=example.org"), waiting.toString());
      id = added.get("cluster").get("id").asLong();
      assertEquals("cluster", ui.get("/api/setup").json().get("mode").asString());
    }

    // A restart: no setup token; root signs in and finds the cluster at its chain.
    X509Certificate intermediate;
    String path = CLUSTERS + "/" + id;

    try (RunningUi ui = start(data)) {
      RunningUi.Browser b = ui.browser();
      signIn(b);
      assertEquals(1, expect(200, b.get(CLUSTERS)).json().size());
      JsonNode issuer = expect(200, b.get(path + "/issuer")).json();
      intermediate =
          TestIssuerChains.intermediate(
                  CLIENT_CA, TestIssuerChains.csrKey(issuer.get("waiting").get("csr").asString()))
              .domain("example.org")
              .make();

      // A chain that is not the CSR's: refused.
      X509Certificate other =
          TestIssuerChains.intermediate(CLIENT_CA, TestIssuerChains.keyPair().getPublic())
              .domain("example.org")
              .make();
      reason(
          400,
          "issuerKeyMismatch",
          b.put(path + "/issuer", chain(TestIssuerChains.pem(other, CLIENT_CA.certificate()))));

      String signed = chain(TestIssuerChains.pem(intermediate, CLIENT_CA.certificate()));
      JsonNode taken = expect(200, b.put(path + "/issuer", signed)).json();
      assertTrue(taken.get("active").has("notAfter"), taken.toString());

      // The signed chain binds the domain; the other details stay editable.
      String moved =
          ClusterFixture.issuedBody("prod", List.of("127.0.0.1:1"), SERVER_CA, "other.org");
      JsonNode outside = reason(409, "state", b.put(path, moved));
      assertTrue(
          outside.get("detail").asString().contains("remove the cluster and add it again"),
          outside.toString());
      String renamed =
          ClusterFixture.issuedBody("prod-eu", List.of("127.0.0.1:1"), SERVER_CA, "example.org");
      assertEquals("prod-eu", expect(200, b.put(path, renamed)).json().get("name").asString());
      expect(200, b.put(path, issuedBody("prod")));
    }

    // Another restart: the enrollment; challenges were in memory.
    try (RunningUi ui = start(data)) {
      FakeCluster fake = ui.bean(FakeCluster.class);
      fake.groups(List.of());
      RunningUi.Browser b = ui.browser();
      expect(200, b.post("/api/auth/login", LOGIN));

      // The session starts locked: unlock first.
      assertEquals(423, b.post(path + "/certificate/challenge", "").status());
      expect(200, b.post("/api/session/unlock", UNLOCK));

      // Root's rule is not admin on *: refused, nothing saved, the first cluster still waits.
      fake.acls(1, List.of(rule(ROOT, "*", "monitor")));
      TestEnrollments.Leaf leaf = TestEnrollments.leaf(CLIENT_CA, ROOT).make();
      JsonNode refused = reason(403, "notAdmin", enroll(b, path, leaf));
      assertTrue(refused.get("detail").asString().contains("rr_acl create-principal"));
      assertEquals("cluster", ui.get("/api/setup").json().get("mode").asString());
      assertEquals(0, count(ui, "SELECT COUNT(*) FROM user_cert"));
      assertEquals(1, count(ui, "SELECT COUNT(*) FROM cluster WHERE state = 'pending'"));
      assertTrue(find(ui, "setup.first-cluster").isEmpty());

      // A B upload is not taken on D.
      reason(
          400,
          "invalid",
          b.put(
              path + "/certificate",
              "{\"format\":\"pem\",\"certificate\":\"x\",\"privateKey\":\"y\"}"));

      // Admin on *: the enrollment, the activation and the end of setup together.
      fake.acls(2, List.of(rule(ROOT, "*", "admin")));
      int before = fake.connects();
      JsonNode done = expect(201, enroll(b, path, leaf)).json();
      assertTrue(done.get("me").get("admin").asBoolean(), done.toString());
      assertEquals("done", ui.get("/api/setup").json().get("mode").asString());
      AuditEvent first = only(ui, "setup.first-cluster", AuditOutcome.OK);
      assertEquals(root, first.userId().orElseThrow());
      assertEquals(id, first.clusterId().orElseThrow());
      assertEquals("issued", first.details().get("mode"));
      only(ui, "cluster.activate", AuditOutcome.OK);
      only(ui, "certificate.enroll", AuditOutcome.OK);

      // The session is an admin now and uses the cluster with the check's session
      // certificate, made for the default lifetime (the step no longer sets it).
      assertEquals("active", expect(200, b.get(path)).json().get("state").asString());
      expect(200, b.get("/api/admin/settings"));
      expect(200, b.get(path + "/groups"));
      assertEquals(before + 1, fake.connects(), "the check's client is pooled");
      SessionCertificate kept =
          ui.bean(SessionCertificates.class).find(b.cookie("JSESSIONID"), id).orElseThrow();
      Instant end = kept.certificate().getNotAfter().toInstant();
      Instant expected = Instant.now().plus(Duration.ofMinutes(60));
      assertTrue(
          Duration.between(end, expected).abs().compareTo(Duration.ofMinutes(2)) < 0,
          "60 minutes: " + end);
    }
  }

  @Test
  void deleteThenUploaded() {
    try (RunningUi ui = start(temp.resolve("data"))) {
      ClusterFixture.setUpThroughFirstAccount(ui);
      ClusterFixture.endSetupMode(ui);
      long id =
          expect(201, ui.post(CLUSTERS, issuedBody("prod")))
              .json()
              .get("cluster")
              .get("id")
              .asLong();

      expect(204, ui.delete(CLUSTERS + "/" + id));
      assertEquals(0, count(ui, "SELECT COUNT(*) FROM cluster"));
      assertEquals(0, count(ui, "SELECT COUNT(*) FROM cluster_issuer"));
      AuditEvent deleted = only(ui, "cluster.delete", AuditOutcome.OK);
      assertEquals(Long.toString(id), deleted.target().orElseThrow());
      assertEquals("cluster", ui.get("/api/setup").json().get("mode").asString());

      // Mode uploaded finishes the step in one request.
      FakeCluster fake = ui.bean(FakeCluster.class);
      fake.acls(1, List.of(rule(ROOT, "*", "admin")));
      expect(201, ui.post(CLUSTERS, uploadedBody("prod")));
      assertEquals("done", ui.get("/api/setup").json().get("mode").asString());
      assertEquals(
          "uploaded", only(ui, "setup.first-cluster", AuditOutcome.OK).details().get("mode"));
    }
  }

  @Test
  void aPendingClusterStaysWhenBClosesTheGate() {
    try (RunningUi ui = start(temp.resolve("data"))) {
      ClusterFixture.setUpThroughFirstAccount(ui);
      ClusterFixture.endSetupMode(ui);
      long pending =
          expect(201, ui.post(CLUSTERS, issuedBody("later")))
              .json()
              .get("cluster")
              .get("id")
              .asLong();
      ui.bean(FakeCluster.class).acls(1, List.of(rule(ROOT, "*", "admin")));
      expect(201, ui.post(CLUSTERS, uploadedBody("prod")));
      assertEquals("done", ui.get("/api/setup").json().get("mode").asString());

      // The pending cluster is the admin's to finish or remove.
      assertEquals(
          "pending", expect(200, ui.get(CLUSTERS + "/" + pending)).json().get("state").asString());
      expect(200, ui.get(CLUSTERS + "/" + pending + "/issuer"));
      expect(204, ui.delete(CLUSTERS + "/" + pending));
    }
  }

  @Test
  void refusals() {
    try (RunningUi ui = start(temp.resolve("data"))) {
      ClusterFixture.setUpThroughFirstAccount(ui);
      ClusterFixture.endSetupMode(ui);

      // A certificate, no trust domain: nothing saved.
      reason(
          400,
          "invalid",
          ui.post(
              CLUSTERS, issuedBody("prod").replace("}", ",\"certificate\":{\"format\":\"pem\"}}")));
      reason(
          400,
          "invalid",
          ui.post(
              CLUSTERS,
              ClusterFixture.issuedBody("prod", List.of("127.0.0.1:1"), SERVER_CA, null)));
      assertEquals(0, count(ui, "SELECT COUNT(*) FROM cluster"));

      // Locked: refused before anything is saved.
      expect(204, ui.post("/api/session/lock", ""));
      assertEquals(423, ui.post(CLUSTERS, issuedBody("prod")).status());
      assertEquals(0, count(ui, "SELECT COUNT(*) FROM cluster"));
      expect(200, ui.post("/api/session/unlock", UNLOCK));
      long id =
          expect(201, ui.post(CLUSTERS, issuedBody("prod")))
              .json()
              .get("cluster")
              .get("id")
              .asLong();

      // A bad chain: refused, still waiting.
      String path = CLUSTERS + "/" + id;
      reason(400, "issuerInvalid", ui.put(path + "/issuer", chain("not a chain")));
      assertEquals(1, count(ui, "SELECT COUNT(*) FROM cluster_issuer"));
      assertEquals("cluster", ui.get("/api/setup").json().get("mode").asString());
    }
  }

  private static RunningUi start(Path data) {
    return RunningUi.start(data, Map.of(), FakeClusterSource.class);
  }

  private static void signIn(RunningUi.Browser b) {
    expect(200, b.post("/api/auth/login", LOGIN));
    expect(200, b.post("/api/session/unlock", UNLOCK));
  }

  /** The browser's side of an enrollment: a challenge, signed, then the {@code PUT}. */
  private static RunningUi.Reply enroll(
      RunningUi.Browser b, String path, TestEnrollments.Leaf leaf) {
    JsonNode challenge = expect(201, b.post(path + "/certificate/challenge", "")).json();
    return b.put(
        path + "/certificate",
        TestEnrollments.body(
            challenge.get("challengeId").asString(),
            leaf.pem(),
            TestEnrollments.sign(leaf.key().getPrivate(), TestEnrollments.bytes(challenge))));
  }

  private static String issuedBody(String name) {
    return ClusterFixture.issuedBody(name, List.of("127.0.0.1:1"), SERVER_CA, "example.org");
  }

  private static String uploadedBody(String name) {
    TestCertificates.Made cert = TestCertificates.ec(ROOT).signedByCa().make();
    return ClusterFixture.clusterBody(
        name,
        List.of("127.0.0.1:1"),
        TestCertificates.pem(List.of(cert.chain().get(1))),
        null,
        cert.certificatePem(),
        cert.keyPem());
  }

  private static JsonNode reason(int status, String reason, RunningUi.Reply reply) {
    assertEquals(status, reply.status(), reply.body());
    JsonNode json = reply.json();
    assertEquals(reason, json.get("reason").asString(), reply.body());
    return json;
  }

  private static AuditEvent only(RunningUi ui, String action, AuditOutcome outcome) {
    List<AuditEvent> rows = find(ui, action).stream().filter(e -> e.outcome() == outcome).toList();
    assertEquals(1, rows.size(), action + " " + outcome + ": " + rows);
    return rows.get(0);
  }
}
