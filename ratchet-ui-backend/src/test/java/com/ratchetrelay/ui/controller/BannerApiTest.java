package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static com.ratchetrelay.ui.controller.IssuerApiTest.chain;
import static com.ratchetrelay.ui.controller.IssuerApiTest.exec;
import static com.ratchetrelay.ui.controller.IssuerApiTest.find;
import static com.ratchetrelay.ui.controller.IssuerApiTest.pending;
import static com.ratchetrelay.ui.controller.IssuerApiTest.waitingKey;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.TestIssuerChains;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * {@code GET /api/banners} (an intermediate ending or ended: who sees it, {@code canAct}, {@code
 * waitingKey}, gone after a rekey), {@code /api/pending}'s {@code pendingClusters}, and the setting
 * {@code issuer.banner-days} under R3's rules.
 */
public class BannerApiTest {

    private static final TestIssuerChains.Ca CA =
            TestIssuerChains.clientCa("clients-ca", Duration.ofDays(400));

    @TempDir Path temp;

    @Test
    void theIssuerBannerAndThePendingClusters() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            RunningUi.Browser bob = ClusterFixture.user(ui, "bob");
            RunningUi.Browser carol = ClusterFixture.user(ui, "carol");
            ui.admins().grant(ClusterFixture.id(carol));
            assertEquals(0, banners(ui).size());

            long id = pending(ui, "prod");
            JsonNode pending = expect(200, ui.get("/api/pending")).json();
            JsonNode clusters = pending.get("pendingClusters");
            assertEquals(1, clusters.size(), pending.toString());
            assertEquals(id, clusters.get(0).get("clusterId").asLong());
            assertEquals("prod", clusters.get(0).get("cluster").asString());
            assertTrue(clusters.get(0).has("waitingSince"));
            assertEquals(1, pending.get("total").asInt());
            assertEquals(
                    0,
                    expect(200, carol.get("/api/pending")).json().get("pendingClusters").size(),
                    "the creator's only");
            assertFalse(expect(200, bob.get("/api/pending")).json().has("pendingClusters"));

            // Signed, ending in ten days: the banner, no longer waiting on a chain.
            String path = "/api/clusters/" + id + "/issuer";
            JsonNode taken =
                    expect(200, ui.put(path, chain(ending(ui, id, Duration.ofDays(10))))).json();
            assertTrue(taken.get("warnings").get(0).asString().contains("ends in 9 days"));
            assertEquals(
                    0, expect(200, ui.get("/api/pending")).json().get("pendingClusters").size());
            JsonNode mine = banners(ui).get(0);
            assertEquals("issuer-expiring", mine.get("kind").asString());
            assertEquals(id, mine.get("clusterId").asLong());
            assertEquals("prod", mine.get("cluster").asString());
            assertEquals(9, mine.get("daysLeft").asInt());
            assertFalse(mine.get("waitingKey").asBoolean());
            assertTrue(mine.get("canAct").asBoolean(), "the pending cluster's creator");
            assertFalse(banners(carol).get(0).get("canAct").asBoolean(), "an admin, not creator");
            assertEquals(0, banners(bob).size(), "not enrolled there");

            // Active, with bob enrolled: he sees it; with a proof of admin on *, he can act.
            exec(ui, "UPDATE cluster SET state = 'active' WHERE id = " + id);
            long bobId = ClusterFixture.id(bob);
            enroll(ui, bobId, id, false);
            JsonNode bobs = banners(bob).get(0);
            assertFalse(bobs.get("canAct").asBoolean());
            assertFalse(banners(ui).get(0).get("canAct").asBoolean(), "creator of active: no");
            exec(ui, "UPDATE user_cert SET admin_all = TRUE WHERE user_id = " + bobId);
            assertTrue(banners(bob).get(0).get("canAct").asBoolean());

            // A rekey waits; ended; then a long chain removes the banner.
            exec(ui, "UPDATE cluster SET state = 'pending' WHERE id = " + id);
            expect(201, ui.post(path + "/rekey", ""));
            assertTrue(banners(ui).get(0).get("waitingKey").asBoolean());
            exec(
                    ui,
                    "UPDATE cluster_issuer SET not_after = "
                            + Instant.now().minusSeconds(60).toEpochMilli()
                            + " WHERE state = 'active'");
            JsonNode ended = banners(ui).get(0);
            assertEquals("issuer-expired", ended.get("kind").asString());
            assertEquals(0, ended.get("daysLeft").asInt());
            assertTrue(
                    expect(200, ui.get(path))
                            .json()
                            .get("warnings")
                            .get(0)
                            .asString()
                            .contains("ended"));
            expect(200, ui.put(path, chain(ending(ui, id, Duration.ofDays(90)))));
            assertEquals(0, banners(ui).size());
            assertEquals(0, banners(bob).size());
        }
    }

    @Test
    void theBannerDaysAreASetting() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            JsonNode settings = expect(200, ui.get("/api/admin/settings")).json();
            assertEquals(30, settings.get("issuerBannerDays").asInt());
            assertEquals("built-in", settings.get("sources").get("issuerBannerDays").asString());

            long id = pending(ui, "prod");
            String path = "/api/clusters/" + id + "/issuer";
            expect(200, ui.put(path, chain(ending(ui, id, Duration.ofDays(20)))));
            assertEquals(1, banners(ui).size());

            ClusterReadApiTest.reason(
                    400, "invalid", ui.put("/api/admin/settings", "{\"issuerBannerDays\":366}"));
            JsonNode changed =
                    expect(200, ui.put("/api/admin/settings", "{\"issuerBannerDays\":10}")).json();
            assertEquals(10, changed.get("issuerBannerDays").asInt());
            assertEquals("admin", changed.get("sources").get("issuerBannerDays").asString());
            assertEquals(0, banners(ui).size(), "read at each call");
            AuditEvent audited = find(ui, "settings.issuer-banner").get(0);
            assertEquals("issuer.banner-days", audited.details().get("setting"));
            assertEquals("30", audited.details().get("old"));
            assertEquals("10", audited.details().get("new"));

            expect(200, ui.put("/api/admin/settings", "{\"reset\":[\"issuerBannerDays\"]}"));
            assertEquals(1, banners(ui).size());
        }

        try (RunningUi ui =
                RunningUi.start(
                        temp.resolve("other"), Map.of("ratchet.ui.issuer.banner-days", "7"))) {
            long root = ClusterFixture.setUp(ui);
            ui.admins().grant(root);
            JsonNode settings = expect(200, ui.get("/api/admin/settings")).json();
            assertEquals(7, settings.get("issuerBannerDays").asInt());
            assertEquals("property", settings.get("sources").get("issuerBannerDays").asString());
            assertEquals(7, settings.get("defaults").get("issuerBannerDays").asInt());
        }
    }

    /** A chain for the cluster's waiting key, ending after the given time. */
    private static String ending(RunningUi ui, long id, Duration left) {
        return TestIssuerChains.intermediate(CA, waitingKey(ui, id))
                .domain("example.org")
                .dates(Instant.now().minusSeconds(60), Instant.now().plus(left))
                .chain();
    }

    /** A D enrollment, stored as U5b will: a certificate row with no key. */
    private static void enroll(RunningUi ui, long userId, long clusterId, boolean admin) {
        long now = Instant.now().toEpochMilli();
        exec(
                ui,
                "INSERT INTO user_cert (user_id, cluster_id, spiffe_id, certificate, fingerprint,"
                        + " key_algorithm, not_before, not_after, private_key, admin_all,"
                        + " rights_checked_at, created_at, updated_at) VALUES ("
                        + userId
                        + ", "
                        + clusterId
                        + ", 'spiffe://example.org/user/bob', '"
                        + TestIssuerChains.pem(CA.certificate())
                        + "', 'f', 'EC P-256', "
                        + now
                        + ", "
                        + (now + Duration.ofDays(30).toMillis())
                        + ", NULL, "
                        + admin
                        + ", "
                        + now
                        + ", "
                        + now
                        + ", "
                        + now
                        + ")");
    }

    private static JsonNode banners(RunningUi ui) {
        return expect(200, ui.get("/api/banners")).json().get("banners");
    }

    private static JsonNode banners(RunningUi.Browser b) {
        return expect(200, b.get("/api/banners")).json().get("banners");
    }
}
