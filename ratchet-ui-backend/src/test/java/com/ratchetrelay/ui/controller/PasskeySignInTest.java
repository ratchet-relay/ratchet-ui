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
import tools.jackson.databind.json.JsonMapper;

/**
 * Passkey sign-in (U3a): one ceremony signs in and unlocks; the method switch; refusals; whole app
 * on SQLite.
 */
public class PasskeySignInTest {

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
    void aPasskeySignsInAndUnlocks() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughRecovery(ui, idp, github, "open", List.of());
            JsonNode method =
                    expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"passkey\"}"))
                            .json();
            assertEquals("passkey", method.get("slug").asString());
            assertEquals("Passkey", method.get("name").asString());
            assertEquals(
                    "exists",
                    ui.post("/api/setup/login-methods", "{\"kind\":\"passkey\"}")
                            .json()
                            .get("reason")
                            .asString(),
                    "one passkey method at most");
            expect(200, ui.put("/api/setup/smtp", "{\"enabled\":false}"));
            expect(201, ui.post("/api/setup/first-account", account("root", PASSWORD)));
            TestAuthenticator key = new TestAuthenticator(ui.baseUrl());
            expect(201, PasskeyFlows.enrol(ui.browser(), key, "laptop"));
            assertEquals(
                    "setup",
                    ui.freshClient()
                            .post("/api/auth/passkey/options", "")
                            .json()
                            .get("reason")
                            .asString(),
                    "only the setup session signs in during setup");
            SignInFixture.finishSetup(ui);

            JsonNode methods = expect(200, ui.freshClient().get("/api/auth/methods")).json();
            assertTrue(methods.get("passkeySignIn").asBoolean());

            RunningUi.Browser b = ui.freshClient();
            JsonNode session = expect(200, PasskeyFlows.signIn(b, key, true)).json();
            assertEquals("root", session.get("userName").asString());
            assertTrue(
                    session.get("unlock").get("unlocked").asBoolean(),
                    "one ceremony signs in and unlocks");
            assertTrue(
                    expect(200, b.get("/api/session"))
                            .json()
                            .get("unlock")
                            .get("unlocked")
                            .asBoolean());

            RunningUi.Browser noPrf = ui.freshClient();
            session = expect(200, PasskeyFlows.signIn(noPrf, key, false)).json();
            assertFalse(
                    session.get("unlock").get("unlocked").asBoolean(), "signed in, still locked");
            expect(200, PasskeyFlows.unlock(noPrf, key));

            key.wrongPrf(true);
            session = expect(200, PasskeyFlows.signIn(ui.freshClient(), key, true)).json();
            assertFalse(
                    session.get("unlock").get("unlocked").asBoolean(),
                    "a wrong PRF output signs in, locked");
            key.wrongPrf(false);

            AuditService audit = ui.bean(AuditService.class);
            assertEquals(
                    3,
                    audit
                            .find(
                                    AuditQuery.builder()
                                            .action("auth.sign-in")
                                            .outcome(AuditOutcome.OK)
                                            .build())
                            .stream()
                            .filter(e -> e.target().orElse("").equals("passkey"))
                            .count());

            // Turned off by an admin: refused.
            SignInFixture.makeAdmin(ui);
            expect(200, ui.put("/api/admin/providers/passkey", "{\"enabled\":false}"));
            assertEquals(
                    "method-off",
                    ui.freshClient()
                            .post("/api/auth/passkey/options", "")
                            .json()
                            .get("reason")
                            .asString());
            assertFalse(
                    ui.freshClient()
                            .get("/api/auth/methods")
                            .json()
                            .get("passkeySignIn")
                            .asBoolean());
        }
    }

    @Test
    void anUnknownPasskeyOrADisabledUserIsRefused() {
        try (RunningUi ui = SignInFixture.start(temp.resolve("data"), github)) {
            SignInFixture.setupThroughRecovery(ui, idp, github, "open", List.of());
            expect(201, ui.post("/api/setup/login-methods", "{\"kind\":\"passkey\"}"));
            expect(200, ui.put("/api/setup/smtp", "{\"enabled\":false}"));
            expect(201, ui.post("/api/setup/first-account", account("root", PASSWORD)));
            expect(
                    204,
                    ui.put(
                            "/api/session/passphrase",
                            PasskeyFlows.passphrase(RunningUi.PASSPHRASE)));
            SignInFixture.finishSetup(ui);
            SignInFixture.makeAdmin(ui);

            RunningUi.Browser carol = ui.freshClient();
            long carolId =
                    expect(201, carol.post("/api/auth/register", account("carol", PASSWORD)))
                            .json()
                            .get("id")
                            .asLong();
            TestAuthenticator carolsKey = new TestAuthenticator(ui.baseUrl());
            expect(201, PasskeyFlows.enrol(carol, carolsKey, "carol's key"));

            // A credential the UI does not know.
            TestAuthenticator stranger = new TestAuthenticator(ui.baseUrl());
            stranger.create(
                    JsonMapper.builder()
                            .build()
                            .readTree(
                                    "{\"rp\":{\"id\":\"localhost\"},"
                                            + "\"user\":{\"id\":\"AAAA\"},\"challenge\":\"AAAA\"}"));
            assertEquals(
                    "wrong-credentials",
                    PasskeyFlows.signIn(ui.freshClient(), stranger, true)
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(401, PasskeyFlows.signIn(ui.freshClient(), stranger, true).status());

            // The passkey signs its own user in; once disabled, refused.
            JsonNode session =
                    expect(200, PasskeyFlows.signIn(ui.freshClient(), carolsKey, true)).json();
            assertEquals("carol", session.get("userName").asString());
            expect(200, ui.post("/api/admin/users/" + carolId + "/disable", ""));
            assertEquals(
                    "disabled",
                    PasskeyFlows.signIn(ui.freshClient(), carolsKey, true)
                            .json()
                            .get("reason")
                            .asString());
            assertEquals(
                    1,
                    ui
                            .bean(AuditService.class)
                            .find(
                                    AuditQuery.builder()
                                            .action("auth.sign-in")
                                            .outcome(AuditOutcome.DENIED)
                                            .build())
                            .stream()
                            .filter(e -> e.target().orElse("").equals("passkey"))
                            .count());
        }
    }

    private static String account(String userName, String password) {
        return "{\"userName\":\"" + userName + "\",\"password\":\"" + password + "\"}";
    }
}
