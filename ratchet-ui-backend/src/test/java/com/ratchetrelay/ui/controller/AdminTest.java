package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeGitHub;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.SignInFixture;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.model.user.UserState;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.service.AuditRetentionService;
import com.ratchetrelay.ui.service.AuditService;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/** The admin API (registrations, users, passwords, login methods, domains, settings); whole app. */
public class AdminTest {

    private static final String PASSWORD = "correct horse battery";
    private static final String TEMPORARY = "a temporary one, given";
    private static final String CHOSEN = "my own choice this time";

    @TempDir Path temp;

    private FakeOidcProvider idp;
    private FakeGitHub github;

    @BeforeEach
    void startProviders() {
        idp = FakeOidcProvider.start();
        github = FakeGitHub.start();
    }

    @AfterEach
    void stopProviders() {
        idp.close();
        github.close();
    }

    @Test
    void registrationsAndUsers() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "approval", List.of());
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));
            SignInFixture.finishSetup(ui);
            long root = ui.get("/api/session").json().get("id").asLong();
            assertFalse(ui.get("/api/session").json().get("admin").asBoolean());
            assertEquals(
                    403,
                    ui.get("/api/admin/registrations").status(),
                    "nobody is an admin until U3");
            ui.admins().grant(root);
            assertTrue(expect(200, ui.get("/api/session")).json().get("admin").asBoolean());

            RunningUi.Browser carol = ui.freshClient();
            idp.nextUser(FakeOidcProvider.User.of("carol", "carol@example.com", true));
            assertEquals("/", carol.signIn("corp"));
            long carolId = carol.get("/api/session").json().get("id").asLong();
            RunningUi.Browser dan = ui.freshClient();
            idp.nextUser(FakeOidcProvider.User.of("dan", "dan@example.com", true));
            assertEquals("/", dan.signIn("corp"));
            long danId = dan.get("/api/session").json().get("id").asLong();
            assertEquals(
                    403, carol.get("/api/session/audit").status(), "pending: only its own session");

            JsonNode pending = expect(200, ui.get("/api/admin/registrations")).json();
            assertEquals(2, pending.size());
            assertEquals(carolId, pending.get(0).get("id").asLong(), "oldest first");
            assertEquals("pending", pending.get(0).get("state").asString());
            assertEquals("carol@example.com", pending.get(0).get("email").asString());
            assertEquals("corp", pending.get(0).get("methods").get(0).get("slug").asString());
            assertTrue(pending.get(0).get("approvedBy").isNull());
            assertEquals(
                    403,
                    ui.postWithoutCsrf("/api/admin/registrations/" + carolId + "/approve", "")
                            .status(),
                    "CSRF");

            // Approve: the user's next request has USER.
            JsonNode approved =
                    expect(200, ui.post("/api/admin/registrations/" + carolId + "/approve", ""))
                            .json();
            assertEquals("active", approved.get("state").asString());
            assertEquals(root, approved.get("approvedBy").asLong());
            assertNotNull(Instant.parse(approved.get("approvedAt").asString()));
            assertEquals(
                    200, carol.get("/api/clusters").status(), "approved: an active user passes");
            assertEquals(
                    "state",
                    ui.post("/api/admin/registrations/" + carolId + "/approve", "")
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(404, ui.post("/api/admin/registrations/999999/approve", "").status());
            assertEquals(
                    403, carol.get("/api/admin/users").status(), "an active user is not an admin");
            assertEquals(
                    "no-local-account",
                    carol.put(
                                    "/api/session/password",
                                    "{\"currentPassword\":\""
                                            + PASSWORD
                                            + "\",\"newPassword\":\""
                                            + CHOSEN
                                            + "\"}")
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(
                    "no-local-account",
                    ui.put(
                                    "/api/admin/users/" + carolId + "/password",
                                    "{\"password\":\"" + TEMPORARY + "\"}")
                            .json()
                            .get("reason")
                            .asString());

            // Refuse: the user is gone, and may register again.
            expect(204, ui.post("/api/admin/registrations/" + danId + "/refuse", ""));
            assertEquals(401, dan.get("/api/session").status(), "the session ended with its user");
            assertEquals(0, ui.get("/api/admin/registrations").json().size());
            assertEquals(
                    404, ui.post("/api/admin/registrations/" + danId + "/refuse", "").status());
            assertEquals(
                    "state",
                    ui.post("/api/admin/registrations/" + carolId + "/refuse", "")
                            .json()
                            .get("reason")
                            .asString(),
                    "an active user is not refused");
            idp.nextUser(FakeOidcProvider.User.of("dan", "dan@example.com", true));
            assertEquals("/", ui.freshClient().signIn("corp"));

            // Disable and enable.
            assertEquals(
                    "self",
                    ui.post("/api/admin/users/" + root + "/disable", "")
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(
                    "disabled",
                    expect(200, ui.post("/api/admin/users/" + carolId + "/disable", ""))
                            .json()
                            .get("state")
                            .asString());
            assertEquals(401, carol.get("/api/session").status(), "disabled: the session ended");
            assertEquals(
                    "state",
                    ui.post("/api/admin/users/" + carolId + "/disable", "")
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(
                    "state",
                    ui.post("/api/admin/users/" + root + "/enable", "")
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(404, ui.post("/api/admin/users/999999/disable", "").status());
            JsonNode enabled =
                    expect(200, ui.post("/api/admin/users/" + carolId + "/enable", "")).json();
            assertEquals("active", enabled.get("state").asString());
            assertEquals(root, enabled.get("approvedBy").asLong(), "the first approval stays");
            idp.nextUser(FakeOidcProvider.User.of("carol", "carol@example.com", true));
            assertEquals("/", carol.signIn("corp"));

            // The list: by state, a page at a time.
            JsonNode all = expect(200, ui.get("/api/admin/users")).json();
            assertEquals(3, all.get("items").size());
            assertTrue(all.get("next").isNull());
            assertEquals(1, ui.get("/api/admin/users?state=pending").json().get("items").size());
            assertEquals(0, ui.get("/api/admin/users?state=disabled").json().get("items").size());
            assertEquals(
                    "invalid",
                    ui.get("/api/admin/users?state=bogus").json().get("reason").asString());
            assertEquals(400, ui.get("/api/admin/users?after=x").status());
            UserRepository users = ui.bean(UserRepository.class);

            for (int i = 0; i < 120; i++) {
                users.create("Paged " + i, null, false, UserState.PENDING, Instant.now());
            }

            JsonNode first = ui.get("/api/admin/users").json();
            assertEquals(100, first.get("items").size());
            long next = first.get("next").asLong();
            assertEquals(next, first.get("items").get(99).get("id").asLong());
            JsonNode second = ui.get("/api/admin/users?after=" + next).json();
            assertEquals(23, second.get("items").size());
            assertTrue(second.get("next").isNull());
            assertEquals(121, ui.get("/api/admin/registrations").json().size());

            // Audited, by the admin, on the user.
            AuditService audit = ui.bean(AuditService.class);
            AuditEvent approve =
                    audit.find(AuditQuery.builder().action("user.approve").build()).get(0);
            assertEquals(root, approve.userId().orElseThrow());
            assertEquals(Long.toString(carolId), approve.target().orElseThrow());
            AuditEvent refuse =
                    audit.find(AuditQuery.builder().action("user.refuse").build()).get(0);
            assertEquals(Long.toString(danId), refuse.target().orElseThrow());
            assertEquals(
                    "User dan",
                    refuse.details().get("name"),
                    "the refused user is gone: its name is kept");
            assertEquals(1, audit.find(AuditQuery.builder().action("user.disable").build()).size());
            assertEquals(1, audit.find(AuditQuery.builder().action("user.enable").build()).size());
        }
    }

    @Test
    void anAdminSetsAPasswordAndTheUserMustChangeIt() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "open", List.of());
            expect(201, ui.post("/api/setup/first-account", account("root", PASSWORD)));
            SignInFixture.finishSetup(ui);
            long root = SignInFixture.makeAdmin(ui);
            RunningUi.Browser frank = ui.freshClient();
            long frankId =
                    expect(201, frank.post("/api/auth/register", account("frank", PASSWORD)))
                            .json()
                            .get("id")
                            .asLong();
            assertFalse(frank.get("/api/session").json().get("mustChangePassword").asBoolean());

            assertEquals(
                    400,
                    ui.put("/api/admin/users/" + frankId + "/password", password("short"))
                            .status());
            assertEquals(
                    400,
                    ui.put(
                                    "/api/admin/users/" + frankId + "/password",
                                    password("frank forgot it again"))
                            .status(),
                    "holds the user name");
            assertEquals(
                    "self",
                    ui.put("/api/admin/users/" + root + "/password", password(TEMPORARY))
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(
                    404, ui.put("/api/admin/users/999999/password", password(TEMPORARY)).status());
            expect(204, ui.put("/api/admin/users/" + frankId + "/password", password(TEMPORARY)));
            assertTrue(
                    expect(200, ui.get("/api/admin/users"))
                            .json()
                            .get("items")
                            .get(1)
                            .get("mustChangePassword")
                            .asBoolean());

            // Frank's open session is held to the change at once.
            assertEquals(403, frank.get("/api/clusters").status());
            assertEquals(403, frank.get("/api/session/audit").status());
            JsonNode held = expect(200, frank.get("/api/session")).json();
            assertTrue(held.get("mustChangePassword").asBoolean());
            assertEquals("active", held.get("state").asString());

            // The old password is gone; the new one signs in, held to the change.
            RunningUi.Browser again = ui.freshClient();
            assertEquals(401, again.post("/api/auth/login", account("frank", PASSWORD)).status());
            assertTrue(
                    expect(200, again.post("/api/auth/login", account("frank", TEMPORARY)))
                            .json()
                            .get("mustChangePassword")
                            .asBoolean());
            assertEquals(403, again.get("/api/clusters").status());

            assertEquals(
                    "wrong-credentials",
                    again.put("/api/session/password", change("not the password", CHOSEN))
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(
                    400,
                    again.put("/api/session/password", change(TEMPORARY, TEMPORARY)).status(),
                    "the same password");
            assertEquals(
                    400, again.put("/api/session/password", change(TEMPORARY, "short")).status());
            expect(204, again.put("/api/session/password", change(TEMPORARY, CHOSEN)));
            assertEquals(
                    200, again.get("/api/clusters").status(), "full rights at the next request");
            assertEquals(
                    401,
                    frank.get("/api/clusters").status(),
                    "the user's other sessions end (U2d)");
            assertFalse(again.get("/api/session").json().get("mustChangePassword").asBoolean());
            expect(200, ui.freshClient().post("/api/auth/login", account("frank", CHOSEN)));

            // Wrong current passwords count as failed sign-ins: two so far, three more, then
            // limited.
            for (int i = 0; i < 3; i++) {
                assertEquals(
                        401,
                        again.put(
                                        "/api/session/password",
                                        change("wrong " + i + " password", CHOSEN + "!"))
                                .status());
            }

            assertEquals(
                    "limited",
                    again.put("/api/session/password", change(CHOSEN, CHOSEN + "!"))
                            .json()
                            .get("reason")
                            .asString());

            AuditService audit = ui.bean(AuditService.class);
            AuditEvent set =
                    audit.find(AuditQuery.builder().action("user.password-set").build()).get(0);
            assertEquals(root, set.userId().orElseThrow());
            assertEquals(Long.toString(frankId), set.target().orElseThrow());
            List<AuditEvent> changes =
                    audit.find(AuditQuery.builder().action("user.password-change").build());
            assertEquals(1, changes.stream().filter(e -> e.outcome() == AuditOutcome.OK).count());
            assertEquals(
                    4, changes.stream().filter(e -> e.outcome() == AuditOutcome.FAILED).count());
            assertEquals(
                    1, changes.stream().filter(e -> e.outcome() == AuditOutcome.DENIED).count());
            AuditEvent ok =
                    changes.stream()
                            .filter(e -> e.outcome() == AuditOutcome.OK)
                            .findFirst()
                            .orElseThrow();
            assertEquals(frankId, ok.userId().orElseThrow());
            assertEquals("true", ok.details().get("was-set-by-admin"));

            for (AuditEvent e : audit.find(AuditQuery.builder().build())) {
                String text = e + " " + e.details();

                for (String secret : List.of(PASSWORD, TEMPORARY, CHOSEN)) {
                    assertFalse(text.contains(secret), "no password in the audit log: " + text);
                }
            }
        }
    }

    @Test
    void loginMethodsDomainsAndSettingsAfterSetup() {
        Map<String, String> properties = new HashMap<>(github.properties());
        properties.put("ratchet.ui.registration.mode", "open");

        try (RunningUi ui = RunningUi.start(temp.resolve("data"), properties)) {
            SignInFixture.setupThroughMail(ui, idp, github, "open", List.of());
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));
            SignInFixture.finishSetup(ui);
            long root = SignInFixture.makeAdmin(ui);

            RunningUi.Reply listed = expect(200, ui.get("/api/admin/providers"));
            assertEquals(3, listed.json().size());
            assertEquals(
                    ui.baseUrl() + "/login/oauth2/code/corp",
                    listed.json().get(0).get("redirectUri").asString());
            assertTrue(listed.json().get(0).get("hasClientSecret").asBoolean());
            assertFalse(listed.body().contains(SignInFixture.SECRET));

            idp.client("partner-ui", "partner-secret-0123456789");
            JsonNode partner =
                    expect(
                                    201,
                                    ui.post(
                                            "/api/admin/providers",
                                            "{\"kind\":\"oidc\",\"name\":\"Partner\","
                                                    + "\"issuer\":\""
                                                    + idp.issuer()
                                                    + "\",\"clientId\":\"partner-ui\","
                                                    + "\"clientSecret\":\"partner-secret-0123456789\"}"))
                            .json();
            assertEquals("partner", partner.get("slug").asString());
            assertEquals(
                    "invalid",
                    ui.post("/api/admin/providers", "{}").json().get("reason").asString());
            assertEquals(
                    "Partner SSO",
                    expect(
                                    200,
                                    ui.put(
                                            "/api/admin/providers/partner",
                                            "{\"name\":\"Partner SSO\"}"))
                            .json()
                            .get("name")
                            .asString());
            assertTrue(
                    expect(200, ui.post("/api/admin/providers/partner/test", ""))
                            .json()
                            .get("ok")
                            .asBoolean());

            // The last enabled method stays.
            expect(200, ui.put("/api/admin/providers/github", "{\"enabled\":false}"));
            expect(200, ui.put("/api/admin/providers/local", "{\"enabled\":false}"));
            expect(200, ui.put("/api/admin/providers/partner", "{\"enabled\":false}"));
            assertEquals(
                    "last-method",
                    ui.put("/api/admin/providers/corp", "{\"enabled\":false}")
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(
                    "last-method",
                    ui.delete("/api/admin/providers/corp").json().get("reason").asString());
            expect(204, ui.delete("/api/admin/providers/partner"));
            assertEquals(404, ui.delete("/api/admin/providers/partner").status());

            // Domains.
            JsonNode domains = expect(200, ui.get("/api/admin/domains")).json();
            assertEquals(0, domains.get("allowedDomains").size());
            assertEquals("built-in", domains.get("source").asString());
            assertEquals(
                    "[\"example.com\"]",
                    expect(
                                    200,
                                    ui.put(
                                            "/api/admin/domains",
                                            "{\"allowedDomains\":[\"Example.com\"]}"))
                            .json()
                            .get("allowedDomains")
                            .toString());
            assertEquals(
                    400,
                    ui.put("/api/admin/domains", "{\"allowedDomains\":[\"not a domain\"]}")
                            .status());
            assertEquals(400, ui.put("/api/admin/domains", "{}").status());
            idp.nextUser(FakeOidcProvider.User.of("o1", "someone@other.com", true));
            assertEquals("/?signin=refused&reason=domain", ui.freshClient().signIn("corp"));

            // Settings; a property gives the registration mode here (step 6 repeated it).
            JsonNode settings = expect(200, ui.get("/api/admin/settings")).json();
            assertEquals("open", settings.get("registrationMode").asString());
            assertFalse(settings.get("recoveryClearAdminsDefault").asBoolean());
            assertEquals(365, settings.get("auditRetentionDays").asInt());
            assertEquals("property", settings.get("sources").get("registrationMode").asString());
            assertEquals("open", settings.get("defaults").get("registrationMode").asString());
            assertEquals(
                    "admin",
                    expect(
                                    200,
                                    ui.put(
                                            "/api/admin/settings",
                                            "{\"registrationMode\":\"approval\"}"))
                            .json()
                            .get("sources")
                            .get("registrationMode")
                            .asString());
            JsonNode changed =
                    expect(
                                    200,
                                    ui.put(
                                            "/api/admin/settings",
                                            "{\"registrationMode\":\"open\","
                                                    + "\"recoveryClearAdminsDefault\":true,\"auditRetentionDays\":30}"))
                            .json();
            assertTrue(changed.get("recoveryClearAdminsDefault").asBoolean());
            assertEquals(30, changed.get("auditRetentionDays").asInt());
            assertEquals(
                    400, ui.put("/api/admin/settings", "{\"auditRetentionDays\":3651}").status());
            assertEquals(
                    400,
                    ui.put("/api/admin/settings", "{\"registrationMode\":\"bogus\"}").status());
            assertEquals(
                    400,
                    ui.put(
                                    "/api/admin/settings",
                                    "{\"recoveryClearAdminsDefault\":false,\"auditRetentionDays\":0}")
                            .status());
            assertTrue(
                    ui.get("/api/admin/settings")
                            .json()
                            .get("recoveryClearAdminsDefault")
                            .asBoolean(),
                    "every value is checked before any is saved");
            assertEquals(30, ui.bean(AuditRetentionService.class).days());

            ui.admins().revoke(root);
            assertEquals(
                    403,
                    ui.get("/api/admin/settings").status(),
                    "no longer an admin: the next request knows");

            AuditService audit = ui.bean(AuditService.class);
            Set<String> actions = new HashSet<>();

            for (AuditEvent e : audit.find(AuditQuery.builder().build())) {
                if (e.userId().orElse(-1L) == root) {
                    actions.add(e.action());
                }
            }

            assertTrue(
                    actions.containsAll(
                            List.of(
                                    "login-method.create",
                                    "login-method.update",
                                    "login-method.delete",
                                    "settings.registration",
                                    "settings.recovery",
                                    "settings.audit-retention")),
                    actions.toString());
            assertEquals(
                    "30",
                    audit.find(AuditQuery.builder().action("settings.audit-retention").build())
                            .get(0)
                            .details()
                            .get("new"));

            for (AuditEvent e : audit.find(AuditQuery.builder().action("login-method.").build())) {
                assertFalse((e + " " + e.details()).contains("partner-secret"), e.toString());
            }
        }
    }

    private static String account(String userName, String password) {
        return "{\"userName\":\"" + userName + "\",\"password\":\"" + password + "\"}";
    }

    private static String password(String value) {
        return "{\"password\":\"" + value + "\"}";
    }

    private static String change(String current, String next) {
        return "{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}";
    }
}
