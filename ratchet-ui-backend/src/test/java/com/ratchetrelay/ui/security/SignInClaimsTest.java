package com.ratchetrelay.ui.security;

import static com.ratchetrelay.ui.security.OidcUserLoader.EmailCheck.NONE;
import static com.ratchetrelay.ui.security.OidcUserLoader.EmailCheck.PROVIDER;
import static com.ratchetrelay.ui.security.OidcUserLoader.EmailCheck.SWITCH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.model.auth.ExternalIdentity;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * How a provider's answer becomes an e-mail: OIDC claims (Entra's {@code xms_edov} too) and the
 * switch, GitHub's address list.
 */
public class SignInClaimsTest {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Test
  void oidcEmailCheck() {
    String e = "a@b.c";
    assertEquals(PROVIDER, OidcUserLoader.emailCheck(e, true, null, false));
    assertEquals(NONE, OidcUserLoader.emailCheck(e, false, true, true), "email_verified wins");
    assertEquals(PROVIDER, OidcUserLoader.emailCheck(e, true, false, false), "email_verified wins");
    assertEquals(PROVIDER, OidcUserLoader.emailCheck(e, null, true, false), "then xms_edov");
    assertEquals(NONE, OidcUserLoader.emailCheck(e, null, false, true), "a false wins the switch");
    assertEquals(NONE, OidcUserLoader.emailCheck(e, null, null, false));
    assertEquals(SWITCH, OidcUserLoader.emailCheck(e, null, null, true), "no claim: the switch");
    assertEquals(NONE, OidcUserLoader.emailCheck(null, true, true, true));
    assertEquals(NONE, OidcUserLoader.emailCheck(" ", null, null, true));
  }

  @Test
  void booleanClaimsComeAsBooleansOrText() {
    assertEquals(Boolean.TRUE, OidcUserLoader.flag(true));
    assertEquals(Boolean.FALSE, OidcUserLoader.flag(false));
    assertEquals(Boolean.TRUE, OidcUserLoader.flag("true"));
    assertEquals(Boolean.TRUE, OidcUserLoader.flag(" 1 "));
    assertEquals(Boolean.FALSE, OidcUserLoader.flag("FALSE"));
    assertEquals(Boolean.FALSE, OidcUserLoader.flag("0"));
    assertNull(OidcUserLoader.flag(null));
    assertNull(OidcUserLoader.flag("yes"));
    assertNull(OidcUserLoader.flag(1));
  }

  @Test
  void aSwitchVerifiedAddressCountsForTheDomainsOnly() {
    ExternalIdentity bySwitch =
        ExternalIdentity.builder("corp", "https://idp", "s")
            .emailVerifiedBySwitch("A@B.org")
            .build();
    assertTrue(bySwitch.emailVerified());
    assertFalse(bySwitch.emailVouched());
    ExternalIdentity byClaim =
        ExternalIdentity.builder("corp", "https://idp", "s").email("a@b.org", true).build();
    assertTrue(byClaim.emailVerified());
    assertTrue(byClaim.emailVouched());
    ExternalIdentity none =
        ExternalIdentity.builder("corp", "https://idp", "s").emailVerifiedBySwitch(null).build();
    assertFalse(none.emailVerified());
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
        email("[{\"email\":\"p@x.org\",\"primary\":true,\"verified\":true}]").emailVerified());

    ExternalIdentity unverified =
        email(
            "[{\"email\":\"p@x.org\",\"primary\":true,\"verified\":false},"
                + "{\"email\":\"v@x.org\",\"primary\":false,\"verified\":true}]");
    assertEquals(
        "p@x.org", unverified.email().orElseThrow(), "a verified secondary does not replace it");
    assertFalse(unverified.emailVerified());

    assertTrue(
        email("[{\"email\":\"v@x.org\",\"primary\":false,\"verified\":true}]").email().isEmpty());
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
