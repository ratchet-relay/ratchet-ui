package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.AuditRetentionService;
import com.ratchetrelay.ui.service.AuditService;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * R3: a property gives a setting's default; an admin's value is stored and wins; a reset deletes it
 * (the property applies again, then the built-in default); sources and defaults in the REST bodies;
 * every change and reset audited.
 */
public class SettingDefaultsTest {

    @TempDir Path temp;

    @Test
    void builtInPropertyAdminAndResetsAcrossRestarts() {
        Path data = temp.resolve("data");
        long admin;

        try (RunningUi ui = RunningUi.start(data)) {
            admin = ClusterFixture.setUp(ui);
            ui.admins().grant(admin);
            JsonNode s = expect(200, ui.get("/api/admin/settings")).json();
            assertEquals(60, s.get("rightsCacheSeconds").asLong());
            assertEquals("built-in", s.get("sources").get("rightsCacheSeconds").asString());
            assertEquals(60, s.get("defaults").get("rightsCacheSeconds").asLong());
            assertEquals("built-in", s.get("sources").get("auditRetentionDays").asString());
            assertEquals(365, s.get("defaults").get("auditRetentionDays").asInt());
            assertEquals("admin", s.get("sources").get("recoveryClearAdminsDefault").asString());
            assertTrue(s.get("defaults").get("recoveryClearAdminsDefault").isNull());
            assertEquals("admin", s.get("sources").get("registrationMode").asString());
            assertTrue(s.get("defaults").get("registrationMode").isNull());
        }

        // A property, nothing stored: followed.
        try (RunningUi ui =
                RunningUi.start(
                        data,
                        Map.of(
                                "ratchet.ui.rights.cache-seconds", "10",
                                "ratchet.ui.audit.retention-days", "90"))) {
            signInAsRoot(ui, admin);
            JsonNode s = expect(200, ui.get("/api/admin/settings")).json();
            assertEquals(10, s.get("rightsCacheSeconds").asLong());
            assertEquals("property", s.get("sources").get("rightsCacheSeconds").asString());
            assertEquals(10, s.get("defaults").get("rightsCacheSeconds").asLong());
            assertEquals(90, s.get("auditRetentionDays").asInt());
            assertEquals("property", s.get("sources").get("auditRetentionDays").asString());
            assertEquals(90, ui.bean(AuditRetentionService.class).days());

            // Repeating the property's value stores nothing: the setting keeps following it.
            expect(200, ui.put("/api/admin/settings", "{\"rightsCacheSeconds\":10}"));
            assertEquals(
                    "property",
                    ui.get("/api/admin/settings")
                            .json()
                            .get("sources")
                            .get("rightsCacheSeconds")
                            .asString());
            assertEquals(0, events(ui, "settings.rights-cache").size());

            // An admin's value wins over the property.
            s =
                    expect(
                                    200,
                                    ui.put(
                                            "/api/admin/settings",
                                            "{\"rightsCacheSeconds\":20,\"auditRetentionDays\":30}"))
                            .json();
            assertEquals(20, s.get("rightsCacheSeconds").asLong());
            assertEquals("admin", s.get("sources").get("rightsCacheSeconds").asString());
            assertEquals(10, s.get("defaults").get("rightsCacheSeconds").asLong());
            assertEquals(
                    Duration.ofSeconds(20),
                    ui.bean(AccessSettingService.class).current().rightsCache());
            List<AuditEvent> set = events(ui, "settings.rights-cache");
            assertEquals(1, set.size());
            assertEquals(
                    Map.of(
                            "setting", "rights.cache-seconds",
                            "change", "set",
                            "old", "10",
                            "new", "20",
                            "old-source", "property",
                            "new-source", "admin"),
                    set.get(0).details());
        }

        // The property changed, a value stored: the stored value wins.
        try (RunningUi ui =
                RunningUi.start(data, Map.of("ratchet.ui.rights.cache-seconds", "15"))) {
            signInAsRoot(ui, admin);
            JsonNode s = expect(200, ui.get("/api/admin/settings")).json();
            assertEquals(20, s.get("rightsCacheSeconds").asLong());
            assertEquals(15, s.get("defaults").get("rightsCacheSeconds").asLong());
            assertEquals(30, s.get("auditRetentionDays").asInt());
            assertEquals(365, s.get("defaults").get("auditRetentionDays").asInt());

            // A reset: back to the property.
            s =
                    expect(
                                    200,
                                    ui.put(
                                            "/api/admin/settings",
                                            "{\"reset\":[\"rightsCacheSeconds\"]}"))
                            .json();
            assertEquals(15, s.get("rightsCacheSeconds").asLong());
            assertEquals("property", s.get("sources").get("rightsCacheSeconds").asString());
            List<AuditEvent> rows = events(ui, "settings.rights-cache");
            assertEquals(2, rows.size());
            AuditEvent reset = rows.get(0);
            assertEquals("reset", reset.details().get("change"));
            assertEquals("20", reset.details().get("old"));
            assertEquals("15", reset.details().get("new"));
            assertEquals("admin", reset.details().get("old-source"));
            assertEquals("property", reset.details().get("new-source"));

            // A reset of what is not stored changes nothing and records nothing.
            expect(200, ui.put("/api/admin/settings", "{\"reset\":[\"rightsCacheSeconds\"]}"));
            assertEquals(2, events(ui, "settings.rights-cache").size());

            // A reset with no property: back to the built-in default.
            s =
                    expect(
                                    200,
                                    ui.put(
                                            "/api/admin/settings",
                                            "{\"reset\":[\"auditRetentionDays\"]}"))
                            .json();
            assertEquals(365, s.get("auditRetentionDays").asInt());
            assertEquals("built-in", s.get("sources").get("auditRetentionDays").asString());
        }

        // The property gone, nothing stored: the built-in default.
        try (RunningUi ui = RunningUi.start(data)) {
            signInAsRoot(ui, admin);
            JsonNode s = expect(200, ui.get("/api/admin/settings")).json();
            assertEquals(60, s.get("rightsCacheSeconds").asLong());
            assertEquals("built-in", s.get("sources").get("rightsCacheSeconds").asString());
        }
    }

    @Test
    void resetsAreChecked() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            ui.admins().grant(ClusterFixture.setUp(ui));
            expect(200, ui.put("/api/admin/settings", "{\"adminProofHours\":48}"));

            RunningUi.Reply both =
                    ui.put(
                            "/api/admin/settings",
                            "{\"rightsCacheSeconds\":5,\"reset\":[\"rightsCacheSeconds\"]}");
            assertEquals(400, both.status(), both.body());
            RunningUi.Reply unknown =
                    ui.put(
                            "/api/admin/settings",
                            "{\"rightsCacheSeconds\":5,\"reset\":[\"adminProofHours\",\"bogus\"]}");
            assertEquals(400, unknown.status(), unknown.body());

            // The stored mode and recovery default have no property behind them.
            RunningUi.Reply noDefault =
                    ui.put(
                            "/api/admin/settings",
                            "{\"rightsCacheSeconds\":5,\"reset\":[\"adminProofHours\",\"registrationMode\"]}");
            assertEquals(409, noDefault.status(), noDefault.body());
            assertEquals("state", noDefault.json().get("reason").asString());
            assertEquals(
                    409,
                    ui.put("/api/admin/settings", "{\"reset\":[\"recoveryClearAdminsDefault\"]}")
                            .status());

            JsonNode s = ui.get("/api/admin/settings").json();
            assertEquals(60, s.get("rightsCacheSeconds").asLong(), "nothing saved");
            assertEquals(48, s.get("adminProofHours").asLong(), "nothing reset");
            assertEquals("open", s.get("registrationMode").asString());
        }
    }

    @Test
    void registrationRecoveryAndDomainsFollowTheirProperties() {
        Map<String, String> properties =
                Map.of(
                        "ratchet.ui.registration.mode", "approval",
                        "ratchet.ui.recovery.clear-admins-default", "true",
                        "ratchet.ui.allowed-domains", "example.com");

        try (RunningUi ui = RunningUi.start(temp.resolve("data"), properties)) {
            // The fixture stores open, false and no domains over the properties.
            ui.admins().grant(ClusterFixture.setUp(ui));
            JsonNode s = expect(200, ui.get("/api/admin/settings")).json();
            assertEquals("open", s.get("registrationMode").asString());
            assertEquals("admin", s.get("sources").get("registrationMode").asString());
            assertEquals("approval", s.get("defaults").get("registrationMode").asString());
            assertFalse(s.get("recoveryClearAdminsDefault").asBoolean());
            assertTrue(s.get("defaults").get("recoveryClearAdminsDefault").asBoolean());
            JsonNode d = expect(200, ui.get("/api/admin/domains")).json();
            assertEquals(0, d.get("allowedDomains").size());
            assertEquals("admin", d.get("source").asString());
            assertEquals("[\"example.com\"]", d.get("default").toString());

            s =
                    expect(
                                    200,
                                    ui.put(
                                            "/api/admin/settings",
                                            "{\"reset\":[\"registrationMode\",\"recoveryClearAdminsDefault\"]}"))
                            .json();
            assertEquals("approval", s.get("registrationMode").asString());
            assertEquals("property", s.get("sources").get("registrationMode").asString());
            assertTrue(s.get("recoveryClearAdminsDefault").asBoolean());
            assertEquals("property", s.get("sources").get("recoveryClearAdminsDefault").asString());

            expect(204, ui.delete("/api/admin/domains"));
            d = expect(200, ui.get("/api/admin/domains")).json();
            assertEquals("[\"example.com\"]", d.get("allowedDomains").toString());
            assertEquals("property", d.get("source").asString());
            expect(204, ui.delete("/api/admin/domains"));

            List<String> changes = new ArrayList<>();

            for (AuditEvent e :
                    ui.bean(AuditService.class)
                            .find(AuditQuery.builder().action("settings.").build())) {
                changes.add(
                        e.action()
                                + " "
                                + e.details().get("setting")
                                + " "
                                + e.details().get("change"));
            }

            assertTrue(
                    changes.containsAll(
                            List.of(
                                    "settings.registration registration.mode reset",
                                    "settings.registration registration.allowed-domains reset",
                                    "settings.recovery recovery.clear-admins-default reset",
                                    "settings.registration registration.mode set",
                                    "settings.registration registration.allowed-domains set",
                                    "settings.recovery recovery.clear-admins-default set")),
                    changes.toString());
            assertEquals(
                    1,
                    changes.stream()
                            .filter(c ->
                                    c.equals(
                                            "settings.registration registration.allowed-domains reset"))
                            .count(),
                    "the second reset changed nothing");
        }
    }

    /** After a restart (sessions are in memory): root signs in again and is named an admin. */
    private static void signInAsRoot(RunningUi ui, long root) {
        expect(
                200,
                ui.post(
                        "/api/auth/login",
                        "{\"userName\":\"root\",\"password\":\""
                                + ClusterFixture.PASSWORD
                                + "\"}"));
        ui.admins().grant(root);
    }

    private static List<AuditEvent> events(RunningUi ui, String action) {
        return ui.bean(AuditService.class).find(AuditQuery.builder().action(action).build());
    }
}
