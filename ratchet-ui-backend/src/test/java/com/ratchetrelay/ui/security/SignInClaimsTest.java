package com.ratchetrelay.ui.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.model.auth.ExternalIdentity;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** How a provider's answer becomes an e-mail: OIDC claims and the switch, GitHub's address list. */
public class SignInClaimsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void oidcEmailVerified() {
        assertTrue(OidcUserLoader.emailVerified("a@b.c", true, false));
        assertFalse(
                OidcUserLoader.emailVerified("a@b.c", false, true),
                "an explicit false wins over the switch");
        assertFalse(OidcUserLoader.emailVerified("a@b.c", null, false));
        assertTrue(
                OidcUserLoader.emailVerified("a@b.c", null, true), "no claim: the switch decides");
        assertFalse(OidcUserLoader.emailVerified(null, true, true));
        assertFalse(OidcUserLoader.emailVerified(" ", null, true));
    }

    @Test
    void gitHubTakesThePrimaryAddress() {
        assertEquals(
                "p@x.org",
                email(
                                "[{\"email\":\"o@x.org\",\"primary\":false,\"verified\":true},"
                                        + "{\"email\":\"P@x.org\",\"primary\":true,\"verified\":true}]")
                        .email()
                        .orElseThrow());
        assertTrue(
                email("[{\"email\":\"p@x.org\",\"primary\":true,\"verified\":true}]")
                        .emailVerified());

        ExternalIdentity unverified =
                email(
                        "[{\"email\":\"p@x.org\",\"primary\":true,\"verified\":false},"
                                + "{\"email\":\"v@x.org\",\"primary\":false,\"verified\":true}]");
        assertEquals(
                "p@x.org",
                unverified.email().orElseThrow(),
                "a verified secondary does not replace it");
        assertFalse(unverified.emailVerified());

        assertTrue(
                email("[{\"email\":\"v@x.org\",\"primary\":false,\"verified\":true}]")
                        .email()
                        .isEmpty());
        assertTrue(email("[]").email().isEmpty());
        assertTrue(email("{\"message\":\"no\"}").email().isEmpty());
    }

    private static ExternalIdentity email(String json) {
        JsonNode list = JSON.readTree(json);
        return GitHubUserLoader.primaryEmail(
                        ExternalIdentity.builder("github", "https://api.github.com", "1"), list)
                .build();
    }
}
