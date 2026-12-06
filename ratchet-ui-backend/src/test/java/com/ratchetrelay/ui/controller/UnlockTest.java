package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeGitHub;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.PasskeyFlows;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.SignInFixture;
import com.ratchetrelay.ui.TestAuthenticator;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.UnlockedKeys;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.service.AuditService;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The B unlock (U3a): passkeys with PRF, the passphrase, locking, wizard step 9; whole app on
 * SQLite.
 */
public class UnlockTest {

    private static final String PASSWORD = "correct horse battery";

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
    void passkeysAndAPassphraseUnlock() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "open", List.of());
            expect(201, ui.post("/api/setup/first-account", account("root", PASSWORD)));
            RunningUi.Browser b = ui.browser();
            TestAuthenticator key = new TestAuthenticator(ui.baseUrl());

            JsonNode unlock = expect(200, b.get("/api/session")).json().get("unlock");
            assertFalse(unlock.get("unlocked").asBoolean());
            assertEquals(0, unlock.get("passkeys").asInt());
            assertEquals("todo", ui.get("/api/setup").step("FIRST_ACCOUNT"));
            assertEquals(
                    "method-off",
                    ui.post("/api/auth/passkey/options", "").json().get("reason").asString(),
                    "passkey sign-in is off unless turned on");

            // The first passkey makes the data key, and unlocks the session that enrolled it.
            JsonNode laptop = expect(201, PasskeyFlows.enrol(b, key, "laptop")).json();
            assertTrue(laptop.get("unlocks").asBoolean());
            assertEquals("laptop", laptop.get("label").asString());
            assertEquals(List.of("usb"), List.of(laptop.get("transports").get(0).asString()));
            unlock = b.get("/api/session").json().get("unlock");
            assertTrue(unlock.get("unlocked").asBoolean());
            assertEquals(1, unlock.get("passkeys").asInt());
            assertEquals("done", ui.get("/api/setup").step("FIRST_ACCOUNT"));
            assertEquals(
                    "already_done",
                    ui.put("/api/setup/smtp", "{\"enabled\":false}")
                            .json()
                            .get("reason")
                            .asString(),
                    "the earlier steps are closed once a user exists");

            // Locked: no new method without unlocking first.
            expect(204, b.post("/api/session/lock", ""));
            assertFalse(b.get("/api/session").json().get("unlock").get("unlocked").asBoolean());
            RunningUi.Reply locked =
                    b.put("/api/session/passphrase", PasskeyFlows.passphrase(RunningUi.PASSPHRASE));
            assertEquals(423, locked.status());
            assertEquals("locked", locked.json().get("reason").asString());
            assertEquals("passkey", locked.json().get("unlockWith").get(0).asString());
            assertEquals(
                    423, b.post("/api/session/passkeys/options", "{\"label\":\"phone\"}").status());

            assertTrue(expect(200, PasskeyFlows.unlock(b, key)).json().get("unlocked").asBoolean());
            assertEquals(
                    "invalid",
                    b.put("/api/session/passphrase", PasskeyFlows.passphrase("too short"))
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(
                    "invalid",
                    b.put("/api/session/passphrase", PasskeyFlows.passphrase(PASSWORD))
                            .json()
                            .get("reason")
                            .asString(),
                    "not the password");
            expect(
                    204,
                    b.put(
                            "/api/session/passphrase",
                            PasskeyFlows.passphrase(RunningUi.PASSPHRASE)));
            assertTrue(b.get("/api/session").json().get("unlock").get("passphrase").asBoolean());

            // The passphrase opens the same data key.
            expect(204, b.post("/api/session/lock", ""));
            assertEquals(
                    "unlock-failed",
                    b.post("/api/session/unlock", unlockWith("not my passphrase at all"))
                            .json()
                            .get("reason")
                            .asString());
            assertTrue(
                    expect(200, b.post("/api/session/unlock", unlockWith(RunningUi.PASSPHRASE)))
                            .json()
                            .get("unlocked")
                            .asBoolean());

            // A wrong PRF output, or none taken with user verification, does not unlock.
            expect(204, b.post("/api/session/lock", ""));
            key.wrongPrf(true);
            assertEquals(
                    "unlock-failed", PasskeyFlows.unlock(b, key).json().get("reason").asString());
            key.wrongPrf(false).userVerification(false);
            assertEquals(
                    "webauthn-failed", PasskeyFlows.unlock(b, key).json().get("reason").asString());
            key.userVerification(true);
            expect(200, PasskeyFlows.unlock(b, key));

            // A passkey without PRF signs in only.
            TestAuthenticator plain = new TestAuthenticator(ui.baseUrl()).prf(false);
            JsonNode phone = expect(201, PasskeyFlows.enrol(b, plain, "phone")).json();
            assertFalse(phone.get("unlocks").asBoolean());
            assertEquals(2, expect(200, b.get("/api/session/passkeys")).json().size());
            assertEquals(1, b.get("/api/session").json().get("unlock").get("passkeys").asInt());
            expect(204, b.delete("/api/session/passkeys/" + phone.get("id").asLong()));
            assertEquals(
                    404, b.delete("/api/session/passkeys/" + phone.get("id").asLong()).status());
            assertEquals(1, expect(200, b.get("/api/session/passkeys")).json().size());

            AuditService audit = ui.bean(AuditService.class);
            assertEquals(
                    2, audit.find(AuditQuery.builder().action("passkey.register").build()).size());
            assertEquals(
                    1,
                    audit.find(
                                    AuditQuery.builder()
                                            .action("passphrase.set")
                                            .outcome(AuditOutcome.OK)
                                            .build())
                            .size());
            assertEquals(
                    1,
                    audit.find(
                                    AuditQuery.builder()
                                            .action("passphrase.set")
                                            .outcome(AuditOutcome.FAILED)
                                            .build())
                            .size(),
                    "the password: audited; too short: not");
            assertEquals(
                    3,
                    audit.find(
                                    AuditQuery.builder()
                                            .action("session.unlock")
                                            .outcome(AuditOutcome.OK)
                                            .build())
                            .size());
            List<AuditEvent> failed =
                    audit.find(
                            AuditQuery.builder()
                                    .action("session.unlock")
                                    .outcome(AuditOutcome.FAILED)
                                    .build());
            assertEquals(3, failed.size());
            String rows =
                    String.join(
                            "\n",
                            ui.bean(Database.class)
                                    .jdbc()
                                    .sql(
                                            "SELECT action || ' ' || COALESCE(error, '') || ' ' || COALESCE(details, '') FROM audit_event")
                                    .query(String.class)
                                    .list());
            assertFalse(rows.contains(RunningUi.PASSPHRASE), "no passphrase in the audit log");
            assertFalse(ui.logText().contains(RunningUi.PASSPHRASE), "no passphrase in the log");

            // Too many failures: limited, even for the right passphrase.
            expect(204, b.post("/api/session/lock", ""));
            int limitedAt = -1;

            for (int i = 0; i < 6 && limitedAt < 0; i++) {
                if (b.post("/api/session/unlock", unlockWith("still not the passphrase")).status()
                        == 429) {
                    limitedAt = i;
                }
            }

            assertTrue(limitedAt >= 0, "limited within six tries");
            assertEquals(
                    429, b.post("/api/session/unlock", unlockWith(RunningUi.PASSPHRASE)).status());
        }
    }

    @Test
    void otherSessionsLoseTheirKeyWhenThePasswordChanges() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughMail(ui, idp, github, "open", List.of());
            expect(201, ui.post("/api/setup/first-account", account("root", PASSWORD)));
            RunningUi.Browser b = ui.browser();
            expect(
                    204,
                    b.put(
                            "/api/session/passphrase",
                            PasskeyFlows.passphrase(RunningUi.PASSPHRASE)));
            SignInFixture.finishSetup(ui);
            assertTrue(
                    b.get("/api/session").json().get("unlock").get("unlocked").asBoolean(),
                    "the first method unlocks the session that set it");

            RunningUi.Browser other = ui.freshClient();
            expect(200, other.post("/api/auth/login", account("root", PASSWORD)));
            assertFalse(
                    other.get("/api/session").json().get("unlock").get("unlocked").asBoolean(),
                    "a password sign-in does not unlock");
            expect(200, other.post("/api/session/unlock", unlockWith(RunningUi.PASSPHRASE)));
            UnlockedKeys keys = ui.bean(UnlockedKeys.class);
            assertEquals(2, keys.size());

            expect(
                    204,
                    b.put(
                            "/api/session/password",
                            "{\"currentPassword\":\""
                                    + PASSWORD
                                    + "\",\"newPassword\":\"another good password\"}"));
            assertEquals(1, keys.size(), "the other session's key is gone");
            assertTrue(
                    b.get("/api/session").json().get("unlock").get("unlocked").asBoolean(),
                    "this session keeps its key");

            expect(204, b.post("/api/session/logout", ""));
            assertEquals(0, keys.size(), "signing out drops the key");
        }
    }

    private static String unlockWith(String passphrase) {
        return "{\"method\":\"passphrase\",\"passphrase\":\"" + passphrase + "\"}";
    }

    private static String account(String userName, String password) {
        return "{\"userName\":\"" + userName + "\",\"password\":\"" + password + "\"}";
    }
}
