package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.AuditService;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The access times under {@code /api/admin/settings}: defaults, changes (checked, audited, in force
 * at once, kept across a restart), and presets by property.
 */
public class AccessSettingsTest {

    @TempDir Path temp;

    @Test
    void changedCheckedAuditedAndKept() {
        Path data = temp.resolve("data");

        try (RunningUi ui = RunningUi.start(data)) {
            ui.admins().grant(ClusterFixture.setUp(ui));
            JsonNode s = expect(200, ui.get("/api/admin/settings")).json();
            assertEquals(300, s.get("clusterIdleCloseSeconds").asLong());
            assertEquals(60, s.get("rightsCacheSeconds").asLong());
            assertEquals(24, s.get("adminProofHours").asLong());
            assertEquals(0, s.get("presets").size());

            RunningUi.Reply bad =
                    ui.put(
                            "/api/admin/settings",
                            "{\"auditRetentionDays\":30,\"adminProofHours\":721}");
            assertEquals(400, bad.status(), bad.body());
            assertEquals(
                    365,
                    ui.get("/api/admin/settings").json().get("auditRetentionDays").asInt(),
                    "nothing saved");

            s =
                    expect(
                                    200,
                                    ui.put(
                                            "/api/admin/settings",
                                            "{\"clusterIdleCloseSeconds\":120,\"rightsCacheSeconds\":5,"
                                                    + "\"adminProofHours\":48}"))
                            .json();
            assertEquals(120, s.get("clusterIdleCloseSeconds").asLong());
            assertEquals(
                    Duration.ofSeconds(5),
                    ui.bean(AccessSettingService.class).current().rightsCache());
            assertEquals(
                    1,
                    ui.bean(AuditService.class)
                            .find(AuditQuery.builder().action("settings.admin-proof").build())
                            .size());
            expect(200, ui.put("/api/admin/settings", "{\"adminProofHours\":48}"));
            assertEquals(
                    1,
                    ui.bean(AuditService.class)
                            .find(AuditQuery.builder().action("settings.admin-proof").build())
                            .size(),
                    "no change, no row");
        }

        try (RunningUi ui = RunningUi.start(data)) {
            assertEquals(
                    Duration.ofHours(48),
                    ui.bean(AccessSettingService.class).current().adminProof());
            assertEquals(
                    Duration.ofSeconds(120),
                    ui.bean(AccessSettingService.class).current().idleClose());
        }
    }

    @Test
    void aPropertyPresetsASetting() {
        try (RunningUi ui =
                RunningUi.start(
                        temp.resolve("data"), Map.of("ratchet.ui.rights.cache-seconds", "10"))) {
            ui.admins().grant(ClusterFixture.setUp(ui));
            JsonNode s = expect(200, ui.get("/api/admin/settings")).json();
            assertEquals(10, s.get("rightsCacheSeconds").asLong());
            assertEquals("rightsCacheSeconds", s.get("presets").get(0).asString());
            expect(200, ui.put("/api/admin/settings", "{\"rightsCacheSeconds\":10}"));
            RunningUi.Reply changed =
                    ui.put(
                            "/api/admin/settings",
                            "{\"rightsCacheSeconds\":20,\"adminProofHours\":2}");
            assertEquals(409, changed.status(), changed.body());
            assertEquals("preset", changed.json().get("reason").asString());
            assertEquals(
                    24,
                    ui.get("/api/admin/settings").json().get("adminProofHours").asLong(),
                    "nothing saved");
        }
    }
}
