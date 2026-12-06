package com.ratchetrelay.ui.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestProperties;
import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.mock.env.MockEnvironment;

public class LoginPresetsTest {

    @Test
    void readsOidcGithubAndLocal() {
        MockEnvironment env =
                new MockEnvironment()
                        .withProperty("ratchet.ui.login.oidc[0].name", "Corporate SSO")
                        .withProperty(
                                "ratchet.ui.login.oidc[0].issuer", "https://login.example.com")
                        .withProperty("ratchet.ui.login.oidc[0].client-id", "ui")
                        .withProperty("ratchet.ui.login.oidc[0].client-secret", "s3cret")
                        .withProperty("ratchet.ui.login.oidc[0].verifies-email", "true")
                        .withProperty("ratchet.ui.login.github.client-id", "gh")
                        .withProperty("ratchet.ui.login.github.client-secret", "gh-secret")
                        .withProperty("ratchet.ui.login.local", "true");
        LoginPresets presets = LoginPresets.read(TestProperties.of(env).login());
        assertEquals(
                List.of("corporate-sso", "github", "local"),
                List.copyOf(presets.methods().keySet()));
        LoginMethod corp = presets.methods().get("corporate-sso");
        assertEquals(LoginMethodKind.OIDC, corp.kind());
        assertEquals("Corporate SSO", corp.displayName());
        assertTrue(corp.verifiesEmail());
        assertTrue(corp.preset());
        assertTrue(corp.enabled());
        assertEquals("s3cret", presets.secret("corporate-sso").orElseThrow());
        assertEquals("GitHub", presets.methods().get("github").displayName());
        assertFalse(presets.methods().get("github").verifiesEmail());
        assertFalse(presets.secret("local").isPresent());
        assertFalse(corp.toString().contains("s3cret"));
    }

    @Test
    void readsEnvironmentVariables() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources()
                .replace(
                        StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                        new SystemEnvironmentPropertySource(
                                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                                Map.of(
                                        "RATCHET_UI_LOGIN_OIDC_0_SLUG", "entra",
                                        "RATCHET_UI_LOGIN_OIDC_0_ISSUER",
                                                "https://login.microsoftonline.com/t/v2.0",
                                        "RATCHET_UI_LOGIN_OIDC_0_CLIENTID", "id",
                                        "RATCHET_UI_LOGIN_OIDC_0_CLIENTSECRET", "x",
                                        "RATCHET_UI_LOGIN_OIDC_0_VERIFIESEMAIL", "true")));
        LoginMethod entra =
                LoginPresets.read(TestProperties.of(env).login()).methods().get("entra");
        assertEquals("https://login.microsoftonline.com/t/v2.0", entra.issuer().orElseThrow());
        assertTrue(entra.verifiesEmail());
    }

    @Test
    void nothingSetIsNoPresets() {
        assertTrue(
                LoginPresets.read(TestProperties.of(new MockEnvironment()).login())
                        .methods()
                        .isEmpty());
    }

    @Test
    void aBadPresetStopsTheStart() {
        assertStops(
                new MockEnvironment()
                        .withProperty("ratchet.ui.login.oidc[0].slug", "x")
                        .withProperty("ratchet.ui.login.oidc[0].issuer", "http://login.example.com")
                        .withProperty("ratchet.ui.login.oidc[0].client-id", "a")
                        .withProperty("ratchet.ui.login.oidc[0].client-secret", "b"),
                "https");
        assertStops(
                new MockEnvironment()
                        .withProperty("ratchet.ui.login.oidc[0].slug", "x")
                        .withProperty(
                                "ratchet.ui.login.oidc[0].issuer", "https://login.example.com")
                        .withProperty("ratchet.ui.login.oidc[0].client-id", "a"),
                "client-secret");
        assertStops(
                new MockEnvironment()
                        .withProperty("ratchet.ui.login.oidc[0].slug", "Bad Slug")
                        .withProperty(
                                "ratchet.ui.login.oidc[0].issuer", "https://login.example.com")
                        .withProperty("ratchet.ui.login.oidc[0].client-id", "a")
                        .withProperty("ratchet.ui.login.oidc[0].client-secret", "b"),
                "slug");
        assertStops(
                new MockEnvironment().withProperty("ratchet.ui.login.github.client-id", "a"),
                "client-secret");
    }

    private static void assertStops(MockEnvironment env, String expected) {
        IllegalStateException e =
                assertThrows(
                        IllegalStateException.class,
                        () -> LoginPresets.read(TestProperties.of(env).login()));
        assertTrue(e.getMessage().contains(expected), e.getMessage());
        assertTrue(
                e.getMessage().startsWith("Cannot start: login method ratchet.ui.login."),
                e.getMessage());
    }
}
