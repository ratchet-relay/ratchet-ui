package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeGitHub;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.SignInFixture;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.service.AuditRetentionService;
import com.ratchetrelay.ui.service.AuditService;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * Reading the audit log (admins: all; users: their own) and the retention delete; whole app on
 * SQLite.
 */
public class AuditApiTest {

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
    void adminsSearchEverythingAndUsersSeeTheirOwn() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "open", List.of());
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));
            SignInFixture.finishSetup(ui);
            long root = SignInFixture.makeAdmin(ui);
            RunningUi.Browser bob = ui.freshClient();
            idp.nextUser(FakeOidcProvider.User.of("bob", "bob@example.com", true));
            assertEquals("/", bob.signIn("corp"));
            long bobId = bob.get("/api/session").json().get("id").asLong();
            expect(204, bob.post("/api/session/logout", ""));
            idp.nextUser(FakeOidcProvider.User.of("bob", "bob@example.com", true));
            assertEquals("/", bob.signIn("corp"));
            assertEquals(
                    401,
                    ui.freshClient()
                            .post(
                                    "/api/auth/login",
                                    "{\"userName\":\"nobody\",\"password\":\"whatever it is\"}")
                            .status());

            // Everything, newest first, with names.
            JsonNode page = expect(200, ui.get("/api/admin/audit")).json();
            assertTrue(page.get("next").isNull());
            long previous = Long.MAX_VALUE;
            boolean namedBob = false;

            for (JsonNode e : page.get("items")) {
                assertTrue(e.get("id").asLong() < previous, "newest first");
                previous = e.get("id").asLong();
                Instant.parse(e.get("at").asString());

                if (!e.get("userId").isNull() && e.get("userId").asLong() == bobId) {
                    assertEquals("User bob", e.get("userName").asString());
                    namedBob = true;
                }
            }

            assertTrue(namedBob);
            JsonNode newest = page.get("items").get(0);
            assertEquals("auth.sign-in", newest.get("action").asString());
            assertEquals("failed", newest.get("outcome").asString());
            assertTrue(newest.get("userId").isNull(), "an unknown account");
            assertEquals("127.0.0.1", newest.get("client").asString());

            // Filters.
            JsonNode signOuts = ui.get("/api/admin/audit?action=auth.sign-out").json().get("items");
            assertEquals(1, signOuts.size());
            assertEquals(bobId, signOuts.get(0).get("userId").asLong());

            for (JsonNode e : ui.get("/api/admin/audit?action=auth.").json().get("items")) {
                assertTrue(e.get("action").asString().startsWith("auth."));
            }

            JsonNode failed = ui.get("/api/admin/audit?outcome=failed").json().get("items");
            assertEquals(1, failed.size());
            JsonNode bobs = ui.get("/api/admin/audit?user=" + bobId).json().get("items");
            assertEquals(4, bobs.size(), "registered, signed in, signed out, signed in: " + bobs);
            assertEquals(
                    0,
                    ui.get("/api/admin/audit?from=" + Instant.now().plus(Duration.ofDays(1)))
                            .json()
                            .get("items")
                            .size());
            assertEquals(
                    0,
                    ui.get("/api/admin/audit?to=2000-01-01T00:00:00Z").json().get("items").size());
            assertEquals(
                    page.get("items").size(),
                    ui.get("/api/admin/audit?from=2000-01-01T00:00:00Z")
                            .json()
                            .get("items")
                            .size());

            for (String bad :
                    List.of(
                            "outcome=nope",
                            "from=yesterday",
                            "to=2026-12-05",
                            "user=bob",
                            "before=x")) {
                assertEquals(
                        "invalid",
                        ui.get("/api/admin/audit?" + bad).json().get("reason").asString(),
                        bad);
            }

            // A user's own events: the same as an admin's search by that user, and nothing else.
            JsonNode own = expect(200, bob.get("/api/session/audit")).json().get("items");
            assertEquals(bobs.toString(), own.toString());
            assertEquals(
                    own.toString(),
                    bob.get("/api/session/audit?user=" + root).json().get("items").toString(),
                    "no user filter there");
            assertEquals(
                    1,
                    bob.get("/api/session/audit?action=auth.sign-out").json().get("items").size());
            assertEquals(403, bob.get("/api/admin/audit").status());
            assertEquals(401, ui.freshClient().get("/api/session/audit").status());

            // Pages of 100, by id.
            AuditService audit = ui.bean(AuditService.class);

            for (int i = 0; i < 150; i++) {
                audit.record(
                        AuditEvent.builder("test.paging", AuditOutcome.OK)
                                .target(Integer.toString(i))
                                .build());
            }

            JsonNode first = ui.get("/api/admin/audit?action=test.paging").json();
            assertEquals(100, first.get("items").size());
            assertEquals("149", first.get("items").get(0).get("target").asString());
            long next = first.get("next").asLong();
            assertEquals(next, first.get("items").get(99).get("id").asLong());
            JsonNode second = ui.get("/api/admin/audit?action=test.paging&before=" + next).json();
            assertEquals(50, second.get("items").size());
            assertEquals("0", second.get("items").get(49).get("target").asString());
            assertTrue(second.get("next").isNull());
            Set<Long> ids = new HashSet<>();

            for (JsonNode e : first.get("items")) {
                ids.add(e.get("id").asLong());
            }

            for (JsonNode e : second.get("items")) {
                assertTrue(ids.add(e.get("id").asLong()), "no event on two pages");
            }
        }
    }

    @Test
    void theRetentionDeleteKeepsWhatIsYoungEnough() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            AuditRetentionService retention = ui.bean(AuditRetentionService.class);
            assertEquals(0, retention.deleteExpired(), "no database yet");
            assertEquals(365, retention.days());
            SignInFixture.setupThroughMail(ui, idp, github, "open", List.of());
            idp.nextUser(FakeOidcProvider.User.of("root", "root@example.com", true));
            assertEquals("/", ui.browser().signIn("corp"));
            SignInFixture.finishSetup(ui);
            SignInFixture.makeAdmin(ui);

            AuditService audit = ui.bean(AuditService.class);
            Instant now = Instant.now();
            audit.record(
                    AuditEvent.builder("test.old", AuditOutcome.OK)
                            .at(now.minus(Duration.ofDays(400)))
                            .build());
            audit.record(
                    AuditEvent.builder("test.old", AuditOutcome.OK)
                            .at(now.minus(Duration.ofDays(366)))
                            .build());
            audit.record(
                    AuditEvent.builder("test.old", AuditOutcome.OK)
                            .at(now.minus(Duration.ofDays(40)))
                            .build());
            int before = audit.find(AuditQuery.builder().build()).size();

            assertEquals(2, retention.deleteExpired());
            List<AuditEvent> left = audit.find(AuditQuery.builder().action("test.old").build());
            assertEquals(1, left.size());
            AuditEvent ran =
                    audit.find(AuditQuery.builder().action("audit.retention").build()).get(0);
            assertEquals("2", ran.details().get("deleted"));
            assertEquals("365", ran.details().get("days"));
            assertFalse(ran.userId().isPresent(), "the job acts for nobody");
            assertEquals(before - 2 + 1, audit.find(AuditQuery.builder().build()).size());

            expect(200, ui.put("/api/admin/settings", "{\"auditRetentionDays\":30}"));
            assertEquals(1, retention.deleteExpired());
            assertEquals(0, retention.deleteExpired());
            assertEquals(
                    2,
                    audit.find(AuditQuery.builder().action("audit.retention").build()).size(),
                    "nothing deleted, nothing recorded");
            assertTrue(audit.find(AuditQuery.builder().action("test.old").build()).isEmpty());
        }
    }
}
