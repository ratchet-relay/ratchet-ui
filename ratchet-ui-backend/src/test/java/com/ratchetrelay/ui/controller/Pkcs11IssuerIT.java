package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.ClusterFixture.issuedBody;
import static com.ratchetrelay.ui.RunningUi.expect;
import static com.ratchetrelay.ui.controller.IssuerApiTest.find;
import static com.ratchetrelay.ui.controller.IssuerApiTest.withKeyStore;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.test.LocalRrd;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.TestSoftHsm;
import com.ratchetrelay.ui.config.SessionCertificates;
import com.ratchetrelay.ui.crypto.IssuerKey;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.certificate.SessionCertificate;
import com.ratchetrelay.ui.model.issuer.Issuer;
import com.ratchetrelay.ui.model.issuer.IssuerState;
import com.ratchetrelay.ui.repository.IssuerRepository;
import com.ratchetrelay.ui.support.Pem;
import com.ratchetrelay.ui.support.SpiffeIds;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.cert.X509Certificate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * A cluster whose issuer key is on a PKCS#11 token (SoftHSM2), against a real server: the key made
 * on the token (nothing sealed in the database), its CSR signed by the real {@code rr_certgen
 * intermediate}, calls over session certificates the token signed, a rekey into the database and
 * back to the token, and the keys the UI stops using named in the audit log for the operator.
 * Skipped, with a message, without SoftHSM2, {@code rrd} or {@code rr_certgen intermediate}.
 */
public class Pkcs11IssuerIT {

  @TempDir Path temp;

  private LocalRrd rrd;
  private String certgen;

  @BeforeEach
  void startServer() throws Exception {
    TestSoftHsm.token();
    Assumptions.assumeTrue(
        LocalRrd.isAvailable(),
        "rrd and rr_certgen are not built: set -Dratchet.server to a "
            + "built server repository (Pkcs11IssuerIT skipped)");
    certgen = IssuerIT.certgen();
    Assumptions.assumeTrue(
        IssuerIT.run(List.of(certgen, "--help"), temp).contains("intermediate --csr"),
        "rr_certgen has no intermediate command: Pkcs11IssuerIT skipped");
    rrd = LocalRrd.start();
  }

  @AfterEach
  void stopServer() throws Exception {
    if (rrd != null) {
      rrd.close();
    }
  }

  @Test
  void callsOverSessionCertificatesSignedOnTheToken() throws Exception {
    String domain = SpiffeIds.trustDomain(LocalRrd.CLIENT_ID);

    try (RunningUi ui = RunningUi.start(temp.resolve("data"), TestSoftHsm.token().properties())) {
      ClusterFixture.setUpThroughFirstCluster(ui, rrd);
      long root = ClusterFixture.id(ui.browser());
      JsonNode stores = expect(200, ui.get("/api/clusters/issuer-key-stores")).json();
      assertEquals("[\"database\",\"pkcs11\"]", stores.get("keyStores").toString());

      // The key is made on the token: its label in the row, nothing sealed in the database.
      String serverCa = ClusterFixture.read(rrd, "client/server-ca.crt");
      String body = issuedBody("issued", List.of(rrd.address().toString()), serverCa, domain);
      JsonNode created = expect(201, ui.post("/api/clusters", withKeyStore(body, "pkcs11"))).json();
      long id = created.get("cluster").get("id").asLong();
      JsonNode waiting = created.get("issuer").get("waiting");
      assertEquals("pkcs11", waiting.get("keyStore").asString());
      String label = waiting.get("keyRef").asString();
      assertTrue(label.startsWith("ratchet-ui-" + id + "-"), label);
      IssuerRepository issuers = ui.bean(IssuerRepository.class);
      Issuer row = issuers.find(id, IssuerState.WAITING).orElseThrow();
      assertTrue(issuers.sealedKey(row.id()).isEmpty(), "no key in the database");
      assertEquals(label, last(ui, "issuer.key-made").details().get("key-ref"));
      assertEquals(
          IssuerKey.publicKeySha256(TestIssuerChains.csrKey(waiting.get("csr").asString())),
          waiting.get("publicKeySha256").asString(),
          "the CSR is signed with the token's key");

      // The operator signs; the user enrolls; calls go over session certificates the token signed.
      X509Certificate onToken = upload(ui, id, waiting, "token");
      ClusterFixture.activate(ui, id);
      List<X509Certificate> enrolled =
          Pem.certificates(Files.readString(rrd.file("client/client.crt")), "enrolled");
      ClusterFixture.enroll(ui, root, id, enrolled, true);
      String path = "/api/clusters/" + id;
      JsonNode me = expect(200, ui.get(path + "/me?refresh=true")).json();
      assertTrue(me.get("admin").asBoolean(), "the server took a session certificate");
      expect(200, ui.get(path + "/groups"));
      SessionCertificate first = sessionCertificate(ui, id);
      first.certificate().verify(onToken.getPublicKey());
      assertEquals(
          "pkcs11",
          expect(200, ui.get(path + "/issuer")).json().get("active").get("keyStore").asString());

      // A rekey into the database: the token's key is left there, named for the operator.
      JsonNode toDatabase =
          expect(201, ui.post(path + "/issuer/rekey", "{\"keyStore\":\"database\"}")).json();
      assertEquals("database", toDatabase.get("waiting").get("keyStore").asString());
      X509Certificate inDatabase = upload(ui, id, toDatabase.get("waiting"), "database");
      assertNotEquals(onToken, inDatabase);
      assertEquals(label, last(ui, "issuer.upload").details().get("replaced-key-left-on-token"));
      assertTrue(ui.logText().contains("The issuer key " + label + " on the PKCS#11 token is no"));
      expect(200, ui.get(path + "/groups"));
      sessionCertificate(ui, id).certificate().verify(inDatabase.getPublicKey());

      // A rekey back to the token, discarded: its key is named too.
      JsonNode back =
          expect(201, ui.post(path + "/issuer/rekey", "{\"keyStore\":\"pkcs11\"}")).json();
      String discarded = back.get("waiting").get("keyRef").asString();
      expect(204, ui.delete(path + "/issuer/waiting"));
      assertEquals(discarded, last(ui, "issuer.discard").details().get("key-left-on-token"));

      // Back on the token, then the cluster removed: its key stays on the token, named.
      JsonNode again =
          expect(201, ui.post(path + "/issuer/rekey", "{\"keyStore\":\"pkcs11\"}")).json();
      String kept = again.get("waiting").get("keyRef").asString();
      expect(204, ui.delete(path));
      assertEquals(kept, last(ui, "cluster.delete").details().get("keys-left-on-token"));
    }
  }

  private X509Certificate upload(RunningUi ui, long id, JsonNode waiting, String dir)
      throws Exception {
    return IssuerIT.signAndUpload(ui, rrd, certgen, temp.resolve("operator-" + dir), id, waiting);
  }

  private static SessionCertificate sessionCertificate(RunningUi ui, long id) {
    String session = ui.browser().cookie("JSESSIONID");
    return ui.bean(SessionCertificates.class).find(session, id).orElseThrow();
  }

  /** The newest audit row of an action. */
  private static AuditEvent last(RunningUi ui, String action) {
    return find(ui, action).get(0);
  }
}
