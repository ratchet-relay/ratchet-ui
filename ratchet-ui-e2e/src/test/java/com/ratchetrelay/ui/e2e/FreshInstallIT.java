package com.ratchetrelay.ui.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Page;
import com.ratchetrelay.ui.e2e.page.SetupPage;
import com.ratchetrelay.ui.e2e.support.AppApi;
import com.ratchetrelay.ui.e2e.support.Chromium;
import com.ratchetrelay.ui.e2e.support.RunningApp;
import com.ratchetrelay.ui.e2e.support.VirtualAuthenticator;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A fresh install: the app opens on the setup page, and the setup token from its log opens setup.
 */
class FreshInstallIT {

  @RegisterExtension static final RunningApp APP = new RunningApp();

  @RegisterExtension static final Chromium CHROMIUM = new Chromium(APP);

  @Test
  void opensOnTheSetupPage() {
    SetupPage setup = SetupPage.openFromRoot(CHROMIUM.page());

    assertThat(setup.heading()).isVisible();
  }

  @Test
  void theSetupTokenFromTheLogOpensASetupSession() {
    Page page = CHROMIUM.page();
    SetupPage.openFromRoot(page);

    APIResponse reply = AppApi.post(page, "/api/setup/session", Map.of("token", APP.setupToken()));

    assertEquals(204, reply.status(), reply.text());
  }

  /** The passkey steps (F2, F3) rely on Chromium's virtual authenticator. */
  @Test
  void theVirtualAuthenticatorIsAPlatformAuthenticator() {
    Page page = CHROMIUM.page();
    SetupPage.openFromRoot(page);
    VirtualAuthenticator authenticator = VirtualAuthenticator.attach(page);

    Object available =
        page.evaluate("() => PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable()");

    assertEquals(Boolean.TRUE, available);
    assertEquals(0, authenticator.credentialCount());
  }
}
