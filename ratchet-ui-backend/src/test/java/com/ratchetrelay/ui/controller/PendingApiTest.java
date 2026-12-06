package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.ANN;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.MARKER;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.clusterWithCertificate;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.fill;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.reason;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.rule;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.unlock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.exception.ErrorCode;
import com.ratchetrelay.client.exception.ServerException;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.FakeCluster;
import com.ratchetrelay.ui.FakeClusterSource;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditService;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * {@code GET /api/pending} through the whole app on SQLite: registrations for UI admins only, the
 * user's certificates within {@code cert.expiry-warning-days} (the setting and its preset), and the
 * per-session marks of shrunk rights (set after a denial and at the recheck at unlock, kept while
 * locked, cleared by {@code /me}); never a cluster call.
 */
public class PendingApiTest {

    @TempDir Path temp;

    @Test
    void registrationsForAdminsOnly() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long root = ClusterFixture.setUp(ui);
            RunningUi.Browser bob = ClusterFixture.user(ui, "bob");
            UserRepository users = ui.bean(UserRepository.class);
            users.create("Carol", null, false, UserState.PENDING, Instant.now());
            users.create("Dan", null, false, UserState.PENDING, Instant.now());

            JsonNode plain = expect(200, ui.get("/api/pending")).json();
            assertNull(plain.get("registrations"), "root is no UI admin yet");
            assertEquals(0, plain.get("total").asInt());
            assertEquals(0, plain.get("certificates").size());
            assertEquals(0, plain.get("rightsChanged").size());

            ui.admins().grant(root);
            JsonNode admin = expect(200, ui.get("/api/pending")).json();
            assertEquals(2, admin.get("registrations").asInt());
            assertEquals(2, admin.get("total").asInt());

            assertNull(expect(200, bob.get("/api/pending")).json().get("registrations"));
            assertEquals(401, ui.freshClient().get("/api/pending").status());
        }
    }

    @Test
    void certificatesWithinTheWarningDays() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            Instant now = Instant.now();
            long soon = clusterWithCertificate(ui, root, "soon", now.plus(Duration.ofDays(10)));
            long gone = clusterWithCertificate(ui, root, "gone", now.minusSeconds(3600));
            clusterWithCertificate(ui, root, "later", now.plus(Duration.ofDays(40)));
            clusterWithCertificate(ui, root, "none", null);

            JsonNode pending = expect(200, ui.get("/api/pending")).json();
            JsonNode certs = pending.get("certificates");
            assertEquals(2, certs.size(), pending.toString());
            assertEquals(2, pending.get("total").asInt(), "no registrations, two certificates");
            assertEquals(gone, certs.get(0).get("clusterId").asLong(), "soonest end first");
            assertEquals("gone", certs.get(0).get("cluster").asString());
            assertTrue(certs.get(0).get("expired").asBoolean());
            assertEquals(0, certs.get(0).get("daysLeft").asLong());
            assertEquals(soon, certs.get(1).get("clusterId").asLong());
            assertEquals(ANN, certs.get(1).get("spiffeId").asString());
            assertFalse(certs.get(1).get("expired").asBoolean());
            assertEquals(9, certs.get(1).get("daysLeft").asLong(), "rounded down");
            assertEquals(
                    Instant.parse(certs.get(1).get("notAfter").asString()).getEpochSecond(),
                    now.plus(Duration.ofDays(10)).getEpochSecond());

            assertEquals(
                    30,
                    expect(200, ui.get("/api/admin/settings"))
                            .json()
                            .get("certExpiryWarningDays")
                            .asLong());
            reason(
                    400,
                    "invalid",
                    ui.put("/api/admin/settings", "{\"certExpiryWarningDays\":366}"));
            reason(400, "invalid", ui.put("/api/admin/settings", "{\"certExpiryWarningDays\":0}"));
            expect(200, ui.put("/api/admin/settings", "{\"certExpiryWarningDays\":45}"));
            assertEquals(3, expect(200, ui.get("/api/pending")).json().get("certificates").size());
            assertEquals(
                    1,
                    ui.bean(AuditService.class)
                            .find(AuditQuery.builder().action("settings.expiry-warning").build())
                            .size());
        }
    }

    @Test
    void aPropertyPresetsTheWarningDays() {
        try (RunningUi ui =
                RunningUi.start(
                        temp.resolve("data"), Map.of("ratchet.ui.cert.expiry-warning-days", "5"))) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            clusterWithCertificate(ui, root, "soon", Instant.now().plus(Duration.ofDays(10)));
            assertEquals(0, expect(200, ui.get("/api/pending")).json().get("certificates").size());

            JsonNode s = expect(200, ui.get("/api/admin/settings")).json();
            assertEquals(5, s.get("certExpiryWarningDays").asLong());
            assertEquals("certExpiryWarningDays", s.get("presets").get(0).asString());
            expect(200, ui.put("/api/admin/settings", "{\"certExpiryWarningDays\":5}"));
            reason(409, "preset", ui.put("/api/admin/settings", "{\"certExpiryWarningDays\":6}"));
        }
    }

    @Test
    void marksFollowTheSessionsRights() {
        try (RunningUi ui =
                RunningUi.start(temp.resolve("data"), Map.of(), FakeClusterSource.class)) {
            long root = ClusterFixture.setUp(ui);
            long id = clusterWithCertificate(ui, root, "prod", Instant.now().plusSeconds(3600));
            FakeCluster fake = fill(ui);
            String path = "/api/clusters/" + id;
            expect(200, ui.get(path + "/me"));
            assertEquals(0, changed(ui).size());

            // Topic admin on orders.* is gone: found after a denial.
            fake.acls(6, List.of(rule(ANN, "*", "monitor"), rule(ANN, "orders.*", "consume")));
            fake.fail("topics", new ServerException(ErrorCode.DENIED, 1, MARKER));
            assertTrue(
                    reason(403, "denied", ui.get(path + "/topics"))
                            .get("rightsChanged")
                            .asBoolean());
            int lists = fake.aclLists();
            int connects = fake.connects();
            JsonNode pending = expect(200, ui.get("/api/pending")).json();
            JsonNode marks = pending.get("rightsChanged");
            assertEquals(1, marks.size(), pending.toString());
            assertEquals(id, marks.get(0).get("clusterId").asLong());
            assertEquals("prod", marks.get(0).get("cluster").asString());
            assertTrue(marks.get(0).has("at"));
            assertEquals(
                    2, pending.get("total").asInt(), "the mark and the certificate ending soon");
            assertEquals(lists, fake.aclLists(), "no cluster call");
            assertEquals(connects, fake.connects(), "no cluster call");

            // Kept while locked; /me clears it.
            expect(204, ui.post("/api/session/lock", ""));
            unlock(ui);
            assertEquals(1, changed(ui).size(), "kept across a lock");
            expect(200, ui.get(path + "/me"));
            assertEquals(0, changed(ui).size(), "cleared by /me");

            // Consume is gone: found by the recheck at unlock.
            fake.acls(7, List.of(rule(ANN, "*", "monitor")));
            expect(204, ui.post("/api/session/lock", ""));
            unlock(ui);
            assertEquals(1, changed(ui).size(), "found at the recheck");
            expect(200, ui.get(path + "/me?refresh=true"));
            assertEquals(0, changed(ui).size());

            // A gain is no loss.
            fake.acls(8, List.of(rule(ANN, "*", "monitor"), rule(ANN, "audit", "publish")));
            fake.fail("groups", new ServerException(ErrorCode.DENIED, 1, MARKER));
            assertTrue(
                    reason(403, "denied", ui.get(path + "/groups"))
                            .get("rightsChanged")
                            .asBoolean(),
                    "the rights differ");
            assertEquals(0, changed(ui).size(), "but none was lost");

            // Every rule is gone.
            fake.acls(9, List.of());
            fake.fail("groups", new ServerException(ErrorCode.DENIED, 1, MARKER));
            reason(403, "denied", ui.get(path + "/groups"));
            assertEquals(1, changed(ui).size());

            // A mark of a cluster gone meanwhile is left out.
            ui.bean(ClusterRepository.class).delete(id);
            assertEquals(0, changed(ui).size());
        }
    }

    private static JsonNode changed(RunningUi ui) {
        return expect(200, ui.get("/api/pending")).json().get("rightsChanged");
    }
}
