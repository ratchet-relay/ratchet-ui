package com.ratchetrelay.ui.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.microsoft.playwright.Page;
import com.ratchetrelay.ui.e2e.page.SetupPage;
import com.ratchetrelay.ui.e2e.support.Chromium;
import com.ratchetrelay.ui.e2e.support.RunningApp;
import com.ratchetrelay.ui.e2e.support.VirtualAuthenticator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A fresh install: the app opens on the setup wizard, and the setup token from its log opens setup.
 */
class FreshInstallIT {

  @RegisterExtension static final RunningApp APP = new RunningApp();

  @RegisterExtension static final Chromium CHROMIUM = new Chromium(APP);

  @Test
  void opensOnTheSetupWizard() {
    SetupPage setup = SetupPage.openFromRoot(CHROMIUM.page());

    assertThat(setup.heading("Before you start")).isVisible();
  }

  @Test
  void theSetupTokenFromTheLogOpensSetup() {
    SetupPage setup = SetupPage.openFromRoot(CHROMIUM.page());
    setup.start();

    setup.enterToken(APP.setupToken());

    assertThat(setup.heading("Environment")).isVisible();
    assertThat(CHROMIUM.page().getByText("PostgreSQL")).isVisible();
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
