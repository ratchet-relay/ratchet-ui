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
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.UserRepository;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * {@code GET /api/pending} through the whole app on SQLite: registrations for UI admins only, no
 * certificate expiry warnings (the UI is not where certificates are issued), and the per-session
 * marks of shrunk rights (set after a denial and at the recheck at unlock, kept while locked,
 * cleared by {@code /me}); never a cluster call.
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
            assertFalse(plain.has("certificates"), "no expiry warnings");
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
    void noCertificateWarningsAndNoSetting() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            clusterWithCertificate(ui, root, "soon", Instant.now().plus(Duration.ofDays(10)));
            clusterWithCertificate(ui, root, "gone", Instant.now().minusSeconds(3600));

            JsonNode pending = expect(200, ui.get("/api/pending")).json();
            assertFalse(pending.has("certificates"), pending.toString());
            assertEquals(
                    0, pending.get("total").asInt(), "expiring certificates count for nothing");
            assertFalse(
                    expect(200, ui.get("/api/admin/settings")).json().has("certExpiryWarningDays"));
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
            assertEquals(1, pending.get("total").asInt(), "the mark");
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
