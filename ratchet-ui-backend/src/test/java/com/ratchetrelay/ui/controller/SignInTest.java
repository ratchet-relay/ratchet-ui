package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeGitHub;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.SignInFixture;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.model.auth.LoginMethodChange;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.LoginMethodService;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/** Sign-in through OIDC and GitHub over real redirects, against the whole application on SQLite. */
public class SignInTest {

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
    void stepNineThroughOidcKeepsSetupAndClosesStepsFiveToSeven() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            RunningUi.Browser stranger = ui.freshClient();
            assertEquals("/?signin=failed", stranger.signIn("corp"), "no such method yet");

            SignInFixture.setupThroughMail(ui, idp, github, "approval", List.of());
            assertEquals("FIRST_ACCOUNT", ui.get("/api/setup").json().get("next").asString());
            assertEquals(
                    "/?signin=refused&reason=setup",
                    stranger.signIn("corp"),
                    "still no setup session");
            assertEquals(401, ui.get("/api/session").status(), "a setup session alone is no user");

            String before = ui.browser().cookie("JSESSIONID");
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));
            assertNotEquals(
                    before, ui.browser().cookie("JSESSIONID"), "a new session id at sign-in");

            Map<String, String> authorize =
                    idp.authorizeRequests().get(idp.authorizeRequests().size() - 1);
            assertEquals("S256", authorize.get("code_challenge_method"), "PKCE");
            assertEquals(ui.baseUrl() + "/login/oauth2/code/corp", authorize.get("redirect_uri"));
            assertTrue(
                    authorize.get("scope").contains("openid")
                            && authorize.get("scope").contains("email"));

            JsonNode session = expect(200, ui.get("/api/session")).json();
            assertEquals(
                    "active",
                    session.get("state").asString(),
                    "the first account is active under approval");
            assertEquals("root@example.com", session.get("email").asString());
            assertTrue(session.get("emailVerified").asBoolean());
            assertEquals("User root", session.get("name").asString());
            assertTrue(session.get("setup").asBoolean(), "the setup session kept SETUP");
            assertEquals("corp", session.get("methods").get(0).get("slug").asString());
            assertEquals("oidc", session.get("methods").get(0).get("kind").asString());

            assertEquals(
                    "todo",
                    ui.get("/api/setup").step("FIRST_ACCOUNT"),
                    "an unlock method is still needed");
            expect(
                    204,
                    ui.put(
                            "/api/session/passphrase",
                            "{\"passphrase\":\"" + RunningUi.PASSPHRASE + "\"}"));
            RunningUi.Reply status = ui.get("/api/setup");
            assertEquals("done", status.step("FIRST_ACCOUNT"));
            assertEquals("FIRST_CLUSTER", status.json().get("next").asString());
            expect(200, ui.get("/api/setup/registration"));
            assertEquals(
                    "already_done",
                    ui.put("/api/setup/registration", "{\"mode\":\"open\"}")
                            .json()
                            .get("reason")
                            .asString(),
                    "steps 5 to 8 are closed after step 9");
            assertEquals(
                    409,
                    ui.post(
                                    "/api/setup/first-account",
                                    "{\"userName\":\"other\",\"password\":\"a-long-password-1\"}")
                            .status());
            assertEquals(503, ui.get("/api/clusters").status(), "setup is not finished");

            // During setup, a second identity makes no user; the first signs in again.
            idp.nextUser(FakeOidcProvider.User.of("someone", "someone@example.com", true));
            assertEquals("/?signin=refused&reason=setup", ui.browser().signIn("corp"));
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));

            // A wrong setup token from a signed-in session: the event carries the session's user.
            assertEquals(401, ui.post("/api/setup/session", "{\"token\":\"WRONG\"}").status());
            AuditEvent wrong =
                    ui.bean(AuditService.class)
                            .find(
                                    AuditQuery.builder()
                                            .action("setup.session")
                                            .outcome(AuditOutcome.FAILED)
                                            .build())
                            .get(0);
            assertEquals(session.get("id").asLong(), wrong.userId().orElseThrow());
        }
    }

    @Test
    void openRegistrationMakesActiveUsersAndEveryApiPathNeedsOne() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "open", List.of());
            assertEquals("/", ui.browser().signIn("corp"));
            SignInFixture.finishSetup(ui);

            RunningUi.Browser anonymous = ui.freshClient();
            assertEquals(401, anonymous.get("/api/clusters").status());
            assertEquals(401, anonymous.get("/api/session").status());
            JsonNode methods = expect(200, anonymous.get("/api/auth/methods")).json();
            assertEquals("open", methods.get("registration").asString());
            assertTrue(methods.get("localSignIn").asBoolean());
            assertTrue(methods.get("localRegistration").asBoolean());
            List<String> slugs = new ArrayList<>();

            for (JsonNode m : methods.get("methods")) {
                slugs.add(m.get("slug").asString());
            }

            assertEquals(List.of("corp", "github", "local"), slugs);
            assertEquals(
                    "/oauth2/authorization/corp",
                    methods.get("methods").get(0).get("signInUrl").asString());
            assertFalse(anonymous.get("/api/auth/methods").body().contains(SignInFixture.SECRET));

            RunningUi.Browser bob = ui.freshClient();
            idp.nextUser(FakeOidcProvider.User.of("bob", "Bob@Example.com", true));
            assertEquals("/", bob.signIn("corp"));
            JsonNode session = expect(200, bob.get("/api/session")).json();
            assertEquals("active", session.get("state").asString());
            assertEquals(
                    "bob@example.com", session.get("email").asString(), "stored in lower case");
            assertFalse(session.get("setup").asBoolean());
            assertEquals(200, bob.get("/api/clusters").status(), "an active user passes");

            // Signing out ends the session.
            expect(204, bob.post("/api/session/logout", ""));
            assertEquals(401, bob.get("/api/session").status());
            assertEquals(
                    1,
                    ui.bean(AuditService.class)
                            .find(AuditQuery.builder().action("auth.sign-out").build())
                            .size());
        }
    }

    @Test
    void approvalMakesPendingUsersAndStateChangesReachTheSession() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "approval", List.of());
            assertEquals("/", ui.browser().signIn("corp"));
            SignInFixture.finishSetup(ui);

            RunningUi.Browser carol = ui.freshClient();
            idp.nextUser(FakeOidcProvider.User.of("carol", "carol@example.com", true));
            assertEquals("/", carol.signIn("corp"));
            JsonNode session = expect(200, carol.get("/api/session")).json();
            assertEquals("pending", session.get("state").asString());
            assertEquals(403, carol.get("/api/clusters").status(), "pending: only its own session");
            long id = session.get("id").asLong();

            SignInFixture.makeAdmin(ui);
            expect(200, ui.post("/api/admin/registrations/" + id + "/approve", ""));
            assertEquals(
                    200,
                    carol.get("/api/clusters").status(),
                    "approved: the next request has USER");
            assertEquals("active", carol.get("/api/session").json().get("state").asString());

            expect(200, ui.post("/api/admin/users/" + id + "/disable", ""));
            assertEquals(401, carol.get("/api/clusters").status(), "disabled: the session ended");
            assertEquals(401, carol.get("/api/session").status());
            assertEquals("/?signin=refused&reason=disabled", carol.signIn("corp"));

            // The provider refuses, or the method is unknown: a failure, audited by its error code.
            idp.refuse("access_denied");
            assertEquals("/?signin=failed", ui.freshClient().signIn("corp"));
            idp.refuse(null);
            assertEquals("/?signin=failed", ui.freshClient().signIn("nope"));
            List<AuditEvent> failed =
                    ui.bean(AuditService.class)
                            .find(
                                    AuditQuery.builder()
                                            .action("auth.sign-in")
                                            .outcome(AuditOutcome.FAILED)
                                            .build());
            assertEquals(2, failed.size(), failed.toString());
            assertEquals("access_denied", failed.get(1).error().orElseThrow());
            assertEquals("corp", failed.get(1).target().orElseThrow());
        }
    }

    @Test
    void theDomainListTakesOnlyVerifiedAddresses() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "open", List.of("example.com"));
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));
            SignInFixture.finishSetup(ui);

            idp.nextUser(FakeOidcProvider.User.of("o1", "someone@other.com", true));
            assertEquals("/?signin=refused&reason=domain", ui.freshClient().signIn("corp"));
            idp.nextUser(FakeOidcProvider.User.of("o2", "someone@eu.example.com", true));
            assertEquals(
                    "/?signin=refused&reason=domain",
                    ui.freshClient().signIn("corp"),
                    "exact match");
            idp.nextUser(FakeOidcProvider.User.of("o3", "someone@example.com", false));
            assertEquals(
                    "/?signin=refused&reason=email-not-verified", ui.freshClient().signIn("corp"));
            idp.nextUser(FakeOidcProvider.User.of("o4", "someone@example.com", null));
            assertEquals(
                    "/?signin=refused&reason=email-not-verified",
                    ui.freshClient().signIn("corp"),
                    "no email_verified, switch off");
            idp.nextUser(FakeOidcProvider.User.of("o5", null, null));
            assertEquals(
                    "/?signin=refused&reason=email-not-verified", ui.freshClient().signIn("corp"));

            // The method's switch: no email_verified counts as verified (an explicit false still
            // does not).
            ui.bean(LoginMethodService.class)
                    .update("corp", LoginMethodChange.builder().verifiesEmail(true).build());
            idp.nextUser(FakeOidcProvider.User.of("o4", "someone@example.com", null));
            assertEquals("/", ui.freshClient().signIn("corp"));
            idp.nextUser(FakeOidcProvider.User.of("o3", "other@example.com", false));
            assertEquals(
                    "/?signin=refused&reason=email-not-verified", ui.freshClient().signIn("corp"));

            // GitHub: the verified primary address counts.
            github.nextUser(
                    new FakeGitHub.User(101, "gh1", null)
                            .email("gh1@other.com", true, true)
                            .email("gh1@example.com", false, true));
            assertEquals(
                    "/?signin=refused&reason=domain",
                    ui.freshClient().signIn("github"),
                    "the primary only");
            github.nextUser(
                    new FakeGitHub.User(102, "gh2", null).email("gh2@example.com", true, false));
            assertEquals(
                    "/?signin=refused&reason=email-not-verified",
                    ui.freshClient().signIn("github"));
            RunningUi.Browser dave = ui.freshClient();
            github.nextUser(
                    new FakeGitHub.User(103, "dave", "Dave").email("dave@example.com", true, true));
            assertEquals("/", dave.signIn("github"));
            JsonNode session = expect(200, dave.get("/api/session")).json();
            assertEquals("Dave", session.get("name").asString());
            assertEquals("github", session.get("methods").get(0).get("kind").asString());

            List<AuditEvent> denied =
                    ui.bean(AuditService.class)
                            .find(
                                    AuditQuery.builder()
                                            .action("auth.sign-in")
                                            .outcome(AuditOutcome.DENIED)
                                            .build());
            assertEquals(8, denied.size(), denied.toString());
            assertEquals("domain", denied.get(denied.size() - 1).details().get("reason"));
            assertEquals("other.com", denied.get(denied.size() - 1).details().get("email-domain"));
        }
    }

    @Test
    void aVerifiedEmailLinksLoginsAndNeverChangesState() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "approval", List.of());
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));
            SignInFixture.finishSetup(ui);

            // The first account links its GitHub login by the verified address.
            long root = ui.get("/api/session").json().get("id").asLong();
            github.nextUser(
                    new FakeGitHub.User(7, "rootgh", null).email("ROOT@example.com", true, true));
            RunningUi.Browser same = ui.freshClient();
            assertEquals("/", same.signIn("github"));
            JsonNode linked = expect(200, same.get("/api/session")).json();
            assertEquals(root, linked.get("id").asLong());
            assertEquals("active", linked.get("state").asString());
            assertEquals(2, linked.get("methods").size());
            assertEquals(
                    "rootgh",
                    linked.get("name").asString(),
                    "named by the provider signed in through");

            // A pending user stays pending when linked.
            RunningUi.Browser erin = ui.freshClient();
            idp.nextUser(FakeOidcProvider.User.of("erin", "erin@example.com", true));
            assertEquals("/", erin.signIn("corp"));
            long erinId = erin.get("/api/session").json().get("id").asLong();
            github.nextUser(
                    new FakeGitHub.User(8, "erin", null).email("erin@example.com", true, true));
            RunningUi.Browser erinGh = ui.freshClient();
            assertEquals("/", erinGh.signIn("github"));
            assertEquals(erinId, erinGh.get("/api/session").json().get("id").asLong());
            assertEquals("pending", erinGh.get("/api/session").json().get("state").asString());

            // An unverified address does not link: a user of its own.
            github.nextUser(
                    new FakeGitHub.User(9, "fake-root", null)
                            .email("root@example.com", true, false));
            RunningUi.Browser impostor = ui.freshClient();
            assertEquals("/", impostor.signIn("github"));
            JsonNode other = impostor.get("/api/session").json();
            assertNotEquals(root, other.get("id").asLong());
            assertEquals("pending", other.get("state").asString());
            assertFalse(other.get("emailVerified").asBoolean());
            assertTrue(other.get("email").isNull(), "the address is root's: one user per address");

            // A disabled user is not linked to.
            SignInFixture.makeAdmin(ui);
            expect(200, ui.post("/api/admin/users/" + erinId + "/disable", ""));
            idp.nextUser(FakeOidcProvider.User.of("erin-2", "erin@example.com", true));
            assertEquals("/?signin=refused&reason=disabled", ui.freshClient().signIn("corp"));

            List<AuditEvent> links =
                    ui.bean(AuditService.class)
                            .find(AuditQuery.builder().action("user.login-linked").build());
            assertEquals(2, links.size());
            assertEquals(Long.toString(erinId), links.get(0).target().orElseThrow());
            assertEquals("github", links.get(0).details().get("method"));
            assertEquals(root, links.get(1).userId().orElseThrow());
            assertNull(links.get(1).error().orElse(null));
            List<AuditEvent> registered =
                    ui.bean(AuditService.class)
                            .find(AuditQuery.builder().action("user.register").build());
            assertEquals(3, registered.size(), "root, erin and the impostor");
            assertNotNull(
                    ui.bean(AuditService.class)
                            .find(AuditQuery.builder().action("setup.first-account").build())
                            .get(0)
                            .userId()
                            .orElse(null));
        }
    }

    @Test
    void oneUserPerAddress() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "open", List.of());
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));
            SignInFixture.finishSetup(ui);

            // An unverified address another user holds is not stored; the sign-in goes on.
            RunningUi.Browser a = ui.freshClient();
            github.nextUser(
                    new FakeGitHub.User(201, "gh-a", null).email("root@example.com", true, false));
            assertEquals("/", a.signIn("github"));
            assertTrue(a.get("/api/session").json().get("email").isNull());

            // A free unverified address is stored, until a verified sign-in claims it.
            RunningUi.Browser b = ui.freshClient();
            github.nextUser(
                    new FakeGitHub.User(202, "gh-b", null)
                            .email("shared@example.com", true, false));
            assertEquals("/", b.signIn("github"));
            long bId = b.get("/api/session").json().get("id").asLong();
            assertEquals(
                    "shared@example.com", b.get("/api/session").json().get("email").asString());
            RunningUi.Browser c = ui.freshClient();
            idp.nextUser(FakeOidcProvider.User.of("c", "shared@example.com", true));
            assertEquals("/", c.signIn("corp"));
            JsonNode cSession = c.get("/api/session").json();
            assertNotEquals(
                    bId, cSession.get("id").asLong(), "an unverified holder is not linked to");
            assertEquals("shared@example.com", cSession.get("email").asString());
            assertTrue(cSession.get("emailVerified").asBoolean());
            assertTrue(
                    b.get("/api/session").json().get("email").isNull(),
                    "the unverified holder lost it");

            // A known user whose provider now gives another user's address keeps its own.
            idp.nextUser(FakeOidcProvider.User.of("c", "root@example.com", true));
            RunningUi.Browser c2 = ui.freshClient();
            assertEquals("/", c2.signIn("corp"));
            assertEquals(
                    cSession.get("id").asLong(), c2.get("/api/session").json().get("id").asLong());
            assertEquals(
                    "shared@example.com", c2.get("/api/session").json().get("email").asString());

            AuditService audit = ui.bean(AuditService.class);
            AuditEvent released =
                    audit.find(AuditQuery.builder().action("user.email-released").build()).get(0);
            assertEquals(Long.toString(bId), released.target().orElseThrow());
            assertEquals(
                    bId,
                    released.userId().orElseThrow(),
                    "the holder sees it among its own events");
            long taken =
                    audit
                            .find(
                                    AuditQuery.builder()
                                            .action("auth.sign-in")
                                            .outcome(AuditOutcome.OK)
                                            .build())
                            .stream()
                            .filter(e -> "true".equals(e.details().get("email-taken")))
                            .count();
            assertEquals(2, taken, "gh-a, and c's second sign-in");
        }
    }

    @Test
    void aHungTokenEndpointFailsTheSignInAfterTheReadTimeout() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "open", List.of());
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            idp.delayToken(Duration.ofSeconds(12));
            long start = System.nanoTime();
            assertEquals("/?signin=failed", ui.browser().signIn("corp"));
            Duration took = Duration.ofNanos(System.nanoTime() - start);
            assertTrue(
                    took.compareTo(Duration.ofSeconds(9)) > 0
                            && took.compareTo(Duration.ofSeconds(18)) < 0,
                    "10 s read timeout, took " + took);
        }
    }
}
