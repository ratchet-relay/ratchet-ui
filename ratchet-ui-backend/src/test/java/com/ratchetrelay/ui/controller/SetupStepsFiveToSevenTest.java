package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The authentication, registration and recovery steps and the audit log, against the whole
 * application.
 */
public class SetupStepsFiveToSevenTest {

    private static final String SECRET = "very-secret-client-secret-0123";

    @TempDir Path temp;

    private FakeOidcProvider idp;

    @BeforeEach
    void startProvider() {
        idp = FakeOidcProvider.start();
    }

    @AfterEach
    void stopProvider() {
        idp.close();
    }

    @Test
    void authenticationThenTheFirstAccountThenTheRest() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            ui.openSetupSession();
            assertEquals(
                    "out_of_order",
                    reason(ui.post("/api/setup/login-methods", oidc("corp", SECRET))),
                    "master key first");
            expect(200, ui.put("/api/setup/public-url", "{\"url\":\"https://ui.example.com\"}"));
            expect(200, ui.put("/api/setup/master-key", "{\"keyStored\":true}"));
            assertEquals(
                    409,
                    ui.put("/api/setup/registration", "{\"mode\":\"open\"}").status(),
                    "the first account first");
            assertEquals(
                    409,
                    ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":false}").status());

            RunningUi.Reply created =
                    expect(201, ui.post("/api/setup/login-methods", oidc("Corporate SSO", SECRET)));
            JsonNode m = created.json();
            assertEquals("corporate-sso", m.get("slug").asString());
            assertEquals("oidc", m.get("kind").asString());
            assertEquals(idp.issuer(), m.get("issuer").asString());
            assertEquals(
                    "https://ui.example.com/login/oauth2/code/corporate-sso",
                    m.get("redirectUri").asString());
            assertTrue(m.get("hasClientSecret").asBoolean());
            assertFalse(m.get("verifiesEmail").asBoolean());
            assertFalse(created.body().contains(SECRET));
            assertEquals("done", ui.get("/api/setup").step("authentication"));
            assertEquals("first-account", ui.get("/api/setup").json().get("next").asString());

            // The authentication step also holds the domains and the verification setting.
            assertEquals(
                    400,
                    ui.put("/api/setup/authentication", "{\"allowedDomains\":[\"*.example.com\"]}")
                            .status());
            JsonNode auth =
                    expect(
                                    200,
                                    ui.put(
                                            "/api/setup/authentication",
                                            "{\"allowedDomains\":[\"Example.com\",\"eu.example.com\"]}"))
                            .json();
            assertEquals(
                    "[\"eu.example.com\",\"example.com\"]", auth.get("allowedDomains").toString());
            assertEquals("admin", auth.get("sources").get("allowedDomains").asString());
            assertFalse(auth.get("localEmailVerification").asBoolean());
            assertFalse(auth.get("localAccounts").asBoolean(), "local accounts are off");

            // The first account, local; then the steps after it.
            expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}"));
            assertTrue(
                    expect(200, ui.get("/api/setup/authentication"))
                            .json()
                            .get("localAccounts")
                            .asBoolean());
            expect(
                    201,
                    ui.post(
                            "/api/setup/first-account",
                            "{\"userName\":\"root\",\"password\":\"correct horse battery\"}"));
            assertEquals("registration", ui.get("/api/setup").json().get("next").asString());
            assertEquals(
                    409,
                    ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":false}").status(),
                    "registration first");
            assertEquals(400, ui.put("/api/setup/registration", "{}").status(), "mode needed");
            assertEquals(
                    400, ui.put("/api/setup/registration", "{\"mode\":\"sometimes\"}").status());
            JsonNode reg =
                    expect(200, ui.put("/api/setup/registration", "{\"mode\":\"approval\"}"))
                            .json();
            assertEquals("approval", reg.get("mode").asString());
            assertEquals("admin", reg.get("source").asString());
            assertFalse(reg.has("allowedDomains"), "the domains moved to authentication");

            assertEquals(400, ui.put("/api/setup/recovery", "{}").status());
            JsonNode rec =
                    expect(200, ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":true}"))
                            .json();
            assertTrue(rec.get("clearAdminsByDefault").asBoolean());

            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals("done", status.step("registration"));
            assertEquals("done", status.step("recovery"));
            assertEquals("smtp", status.json().get("next").asString());

            // The first account goes back: changes are kept, but not one that locks it out.
            expect(200, ui.put("/api/setup/registration", "{\"mode\":\"open\"}"));
            assertEquals(
                    "[\"eu.example.com\",\"example.com\"]",
                    ui.get("/api/setup/authentication").json().get("allowedDomains").toString(),
                    "domains kept");
            expect(200, ui.put("/api/setup/login-methods/corporate-sso", "{\"enabled\":false}"));
            assertEquals(
                    "locks-you-out",
                    reason(ui.put("/api/setup/login-methods/local", "{\"enabled\":false}")),
                    "root signs in with its password");
            assertEquals("locks-you-out", reason(ui.delete("/api/setup/login-methods/local")));
            assertEquals("smtp", ui.get("/api/setup").json().get("next").asString());
        }

        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals("done", status.step("token"), "setup started before the restart");
            assertEquals("done", status.step("authentication"), "local accounts are on");
            assertEquals("done", status.step("first-account"));
            assertEquals("done", status.step("registration"));
            assertEquals("done", status.step("recovery"));
            assertEquals("smtp", status.json().get("next").asString());
        }
    }

    @Test
    void loginMethodRules() throws SQLException {
        Path data = temp.resolve("data");

        try (RunningUi ui = RunningUi.start(data)) {
            ui.setupThroughMasterKey();
            expect(201, ui.post("/api/setup/login-methods", oidc("Corp", SECRET)));
            assertEquals(
                    "exists", reason(ui.post("/api/setup/login-methods", oidc("Corp", SECRET))));
            JsonNode gh =
                    expect(
                                    201,
                                    ui.post(
                                            "/api/setup/login-methods",
                                            "{\"kind\":\"github\",\"clientId\":\"gh-id\",\"clientSecret\":\"gh-secret\"}"))
                            .json();
            assertEquals("github", gh.get("slug").asString());
            assertEquals("GitHub", gh.get("name").asString());
            assertEquals(
                    "exists",
                    reason(
                            ui.post(
                                    "/api/setup/login-methods",
                                    "{\"kind\":\"github\",\"slug\":\"gh2\",\"clientId\":\"a\",\"clientSecret\":\"b\"}")),
                    "one GitHub");
            assertEquals(
                    "invalid",
                    reason(
                            ui.post(
                                    "/api/setup/login-methods",
                                    "{\"kind\":\"local\",\"clientId\":\"x\"}")));
            JsonNode local =
                    expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}")).json();
            assertEquals("local", local.get("slug").asString());
            assertTrue(local.get("redirectUri").isNull());
            assertEquals(
                    "exists", reason(ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}")));

            assertEquals(
                    "invalid",
                    reason(ui.post("/api/setup/login-methods", "{\"name\":\"x\"}")),
                    "kind needed");
            assertEquals(
                    "invalid",
                    reason(
                            ui.post(
                                    "/api/setup/login-methods",
                                    "{\"kind\":\"oidc\",\"name\":\"x\",\"issuer\":\""
                                            + idp.issuer()
                                            + "\",\"clientId\":\"a\"}")),
                    "secret needed");
            assertEquals(
                    "invalid",
                    reason(
                            ui.post(
                                    "/api/setup/login-methods",
                                    "{\"kind\":\"oidc\",\"slug\":\"Bad Slug\",\"issuer\":\""
                                            + idp.issuer()
                                            + "\",\"clientId\":\"a\",\"clientSecret\":\"b\"}")));
            assertEquals(
                    "invalid",
                    reason(
                            ui.post(
                                    "/api/setup/login-methods",
                                    "{\"kind\":\"oidc\",\"slug\":\"local\",\"issuer\":\""
                                            + idp.issuer()
                                            + "\",\"clientId\":\"a\",\"clientSecret\":\"b\"}")));
            RunningUi.Reply plain =
                    ui.post(
                            "/api/setup/login-methods",
                            "{\"kind\":\"oidc\",\"name\":\"x\",\"issuer\":\"http://login.example.com\",\"clientId\":\"a\","
                                    + "\"clientSecret\":\"b\"}");
            assertTrue(plain.json().get("detail").asString().contains("https"), plain.body());
            idp.claimIssuer("https://other.example.com");
            RunningUi.Reply lie = ui.post("/api/setup/login-methods", oidc("Liar", SECRET));
            assertEquals(400, lie.status());
            assertTrue(
                    lie.json().get("detail").asString().contains("other.example.com"), lie.body());
            idp.claimIssuer(null);

            // Update: the secret stays unless given, the slug and kind are fixed.
            JsonNode changed =
                    expect(
                                    200,
                                    ui.put(
                                            "/api/setup/login-methods/corp",
                                            "{\"name\":\"Corporate\",\"verifiesEmail\":true}"))
                            .json();
            assertEquals("Corporate", changed.get("name").asString());
            assertTrue(changed.get("verifiesEmail").asBoolean());
            assertEquals(
                    SECRET, ui.bean(LoginMethodService.class).clientSecret("corp").orElseThrow());
            expect(
                    200,
                    ui.put(
                            "/api/setup/login-methods/corp",
                            "{\"clientSecret\":\"new-secret-value\"}"));
            assertEquals(
                    "new-secret-value",
                    ui.bean(LoginMethodService.class).clientSecret("corp").orElseThrow());
            assertEquals(
                    "invalid",
                    reason(ui.put("/api/setup/login-methods/corp", "{\"kind\":\"github\"}")));
            assertEquals(
                    "invalid",
                    reason(ui.put("/api/setup/login-methods/corp", "{\"slug\":\"other\"}")));
            assertEquals(
                    "not-found",
                    reason(ui.put("/api/setup/login-methods/nope", "{\"name\":\"x\"}")));

            // Test: OK, then the provider fails.
            assertTrue(
                    expect(200, ui.post("/api/setup/login-methods/corp/test", "{}"))
                            .json()
                            .get("ok")
                            .asBoolean());
            idp.answer(500);
            JsonNode failed =
                    expect(200, ui.post("/api/setup/login-methods/corp/test", "{}")).json();
            assertFalse(failed.get("ok").asBoolean());
            assertTrue(failed.get("problem").asString().contains("500"));
            idp.answer(200);

            List<String> slugs = new ArrayList<>();

            for (JsonNode n : expect(200, ui.get("/api/setup/login-methods")).json()) {
                slugs.add(n.get("slug").asString());
            }

            assertEquals(List.of("corp", "github", "local"), slugs);
            assertFalse(ui.get("/api/setup/login-methods").body().contains("secret-value"));

            expect(204, ui.delete("/api/setup/login-methods/github"));
            assertEquals("not-found", reason(ui.delete("/api/setup/login-methods/github")));
        }

        // On disk: sealed, never the secret.
        try (Connection c = RunningUi.connect(data);
                Statement s = c.createStatement();
                ResultSet rs =
                        s.executeQuery(
                                "SELECT client_secret FROM auth_provider WHERE slug = 'corp'")) {
            assertTrue(rs.next());
            String stored = rs.getString(1);
            assertFalse(stored.contains("new-secret-value"));
            assertTrue(stored.length() > 40, stored);
        }
    }

    @Test
    void presetsForAuthenticationRegistrationAndRecovery() {
        Map<String, String> presets =
                Map.of(
                        "ratchet.ui.login.oidc[0].slug", "corp",
                        "ratchet.ui.login.oidc[0].issuer", idp.issuer(),
                        "ratchet.ui.login.oidc[0].client-id", "ui",
                        "ratchet.ui.login.oidc[0].client-secret", SECRET,
                        "ratchet.ui.registration.mode", "approval",
                        "ratchet.ui.allowed-domains", "example.com,example.org",
                        "ratchet.ui.recovery.clear-admins-default", "false");
        Path data = temp.resolve("data");

        try (RunningUi ui = RunningUi.start(data, presets)) {
            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals("preset", status.step("authentication"));
            // Steps 6 and 7: a property gives a default, so they are done and changeable (R3).
            assertEquals("done", status.step("registration"));
            assertEquals("done", status.step("recovery"));
            assertEquals("token", status.json().get("next").asString());
            ui.setupThroughMasterKey();
            assertEquals("first-account", ui.get("/api/setup").json().get("next").asString());

            JsonNode corp = expect(200, ui.get("/api/setup/login-methods")).json().get(0);
            assertTrue(corp.get("preset").asBoolean());
            assertEquals(
                    "https://ui.example.com/login/oauth2/code/corp",
                    corp.get("redirectUri").asString());
            assertEquals(
                    "preset", reason(ui.put("/api/setup/login-methods/corp", "{\"name\":\"x\"}")));
            assertEquals("preset", reason(ui.delete("/api/setup/login-methods/corp")));
            RunningUi.Reply clash =
                    ui.post(
                            "/api/setup/login-methods",
                            "{\"kind\":\"oidc\",\"slug\":\"corp\",\"issuer\":\""
                                    + idp.issuer()
                                    + "\",\"clientId\":\"a\",\"clientSecret\":\"b\"}");
            assertEquals("exists", reason(clash), clash.body());
            expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"local\"}"));
            assertTrue(
                    expect(200, ui.post("/api/setup/login-methods/corp/test", "{}"))
                            .json()
                            .get("ok")
                            .asBoolean());

            JsonNode reg = expect(200, ui.get("/api/setup/registration")).json();
            assertEquals("approval", reg.get("mode").asString());
            assertEquals("property", reg.get("source").asString());
            assertEquals("approval", reg.get("default").asString());
            JsonNode auth = expect(200, ui.get("/api/setup/authentication")).json();
            assertEquals("property", auth.get("sources").get("allowedDomains").asString());
            assertEquals(
                    "[\"example.com\",\"example.org\"]", auth.get("allowedDomains").toString());
            JsonNode rec = expect(200, ui.get("/api/setup/recovery")).json();
            assertFalse(rec.get("clearAdminsByDefault").asBoolean());
            assertEquals("property", rec.get("source").asString());

            // The wizard may still change them once the first account exists: stored, over the
            // property.
            expect(
                    201,
                    ui.post(
                            "/api/setup/first-account",
                            "{\"userName\":\"root\",\"password\":\"correct horse battery\"}"));
            reg = expect(200, ui.put("/api/setup/registration", "{\"mode\":\"open\"}")).json();
            assertEquals("open", reg.get("mode").asString());
            assertEquals("admin", reg.get("source").asString());
            assertEquals("approval", reg.get("default").asString());
            assertEquals(
                    "property",
                    ui.get("/api/setup/authentication")
                            .json()
                            .get("sources")
                            .get("allowedDomains")
                            .asString());
            rec =
                    expect(200, ui.put("/api/setup/recovery", "{\"clearAdminsByDefault\":true}"))
                            .json();
            assertTrue(rec.get("clearAdminsByDefault").asBoolean());
            assertEquals("admin", rec.get("source").asString());
            assertFalse(rec.get("default").asBoolean());
            assertEquals(
                    SECRET, ui.bean(LoginMethodService.class).clientSecret("corp").orElseThrow());
        }
    }

    @Test
    void theAuditLogHasEveryStepAndNoSecret() {
        try (RunningUi ui = RunningUi.start(temp.resolve("data"))) {
            assertEquals(401, ui.post("/api/setup/session", "{\"token\":\"WRONG\"}").status());
            ui.setupThroughMasterKey();
            expect(201, ui.post("/api/setup/login-methods", oidc("Corp", SECRET)));
            expect(
                    200,
                    ui.put(
                            "/api/setup/login-methods/corp",
                            "{\"clientSecret\":\"" + SECRET + "-2\"}"));
            expect(
                    200,
                    ui.put("/api/setup/authentication", "{\"allowedDomains\":[\"example.com\"]}"));

            List<AuditEvent> events =
                    new ArrayList<>(ui.bean(AuditService.class).find(AuditQuery.builder().build()));
            java.util.Collections.reverse(events);
            List<String> actions = new ArrayList<>();

            for (AuditEvent e : events) {
                actions.add(e.action() + ":" + e.outcome().id());
                assertEquals("127.0.0.1", e.client().orElse(null), e.toString());
                assertTrue(e.at().isPresent());
                assertNull(e.userId().orElse(null));
                assertFalse(e.details().toString().contains(SECRET), e.details().toString());
                assertFalse(e.error().orElse("").contains(SECRET));
            }

            assertEquals(
                    List.of(
                            "setup.session:failed",
                            "setup.session:ok",
                            "setup.public-url:ok",
                            "setup.master-key:ok",
                            "login-method.create:ok",
                            "login-method.update:ok",
                            "settings.registration:ok"),
                    actions);
            AuditEvent update = events.get(5);
            assertEquals("corp", update.target().orElseThrow());
            assertEquals("client-secret", update.details().get("changed"));
            assertEquals("https://ui.example.com", events.get(2).details().get("url"));

            AuditService log = ui.bean(AuditService.class);
            assertEquals(2, log.find(AuditQuery.builder().action("setup.session").build()).size());
            assertEquals(1, log.find(AuditQuery.builder().action("settings.").build()).size());
            assertEquals(
                    1, log.find(AuditQuery.builder().outcome(AuditOutcome.FAILED).build()).size());
            List<AuditEvent> page = log.find(AuditQuery.builder().limit(3).build());
            assertEquals(3, page.size());
            assertEquals("settings.registration", page.get(0).action());
            List<AuditEvent> next =
                    log.find(
                            AuditQuery.builder()
                                    .limit(3)
                                    .beforeId(page.get(2).id().orElseThrow())
                                    .build());
            assertEquals("setup.master-key", next.get(0).action());
        }
    }

    private String oidc(String name, String secret) {
        return "{\"kind\":\"oidc\",\"name\":\""
                + name
                + "\",\"issuer\":\""
                + idp.issuer()
                + "\",\"clientId\":\"ratchet-ui\",\"clientSecret\":\""
                + secret
                + "\"}";
    }

    private static String reason(RunningUi.Reply reply) {
        JsonNode r = reply.json().get("reason");
        return r == null ? "HTTP " + reply.status() + " " + reply.body() : r.asString();
    }
}
