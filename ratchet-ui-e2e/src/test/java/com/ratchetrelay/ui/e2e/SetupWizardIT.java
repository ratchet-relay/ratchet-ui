package com.ratchetrelay.ui.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.ratchetrelay.ui.TestMail;
import com.ratchetrelay.ui.e2e.page.SetupPage;
import com.ratchetrelay.ui.e2e.support.Chromium;
import com.ratchetrelay.ui.e2e.support.RunningApp;
import com.ratchetrelay.ui.e2e.support.VirtualAuthenticator;
import jakarta.mail.internet.MimeMessage;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The whole wizard on a fresh install: local accounts on, mail proved by the code it sends, the
 * first account made with a local password, registration and recovery as recommended, a passkey
 * with PRF from Chromium's virtual authenticator, then Finish setup.
 */
class SetupWizardIT {

  private static final String ADDRESS = "ana@corp.example";

  @RegisterExtension static final RunningApp APP = new RunningApp();

  @RegisterExtension static final Chromium CHROMIUM = new Chromium(APP);

  private static TestMail mail;

  @BeforeAll
  static void startMail() {
    mail = TestMail.start();
  }

  @AfterAll
  static void stopMail() {
    mail.close();
  }

  @Test
  void localAccountsFromTheTokenToFinish() {
    Page page = CHROMIUM.page();
    SetupPage setup = SetupPage.openFromRoot(page);
    setup.start();
    setup.enterToken(APP.setupToken());
    assertThat(setup.heading("Environment")).isVisible();
    setup.continueStep();
    setup.bindMasterKey();

    assertThat(setup.heading("Authentication")).isVisible();
    setup.turnOnLocalAccounts();
    setup.continueStep();

    assertThat(setup.heading("Email")).isVisible();
    setup.sendMailCode(mail.smtpPort(), "ratchet@corp.example", ADDRESS);
    assertThat(page.getByText("Code sent")).isVisible();
    MimeMessage check = mail.last(1, ADDRESS);
    setup.confirmMailCode(TestMail.code(check));
    assertThat(page.getByText("The code matched. These settings are saved.")).isVisible();
    setup.continueStep();

    assertThat(setup.heading("First account")).isVisible();
    setup.createLocalAccount(ADDRESS, "Long-Enough-Password-1");
    assertThat(
            page.getByText(
                ADDRESS + ". You finish setup with this account.",
                new Page.GetByTextOptions().setExact(false)))
        .isVisible();
    setup.continueStep();

    assertThat(setup.heading("Registration")).isVisible();
    assertThat(setup.choice("Approval")).isChecked();
    setup.continueStep();

    assertThat(setup.heading("Recovery")).isVisible();
    assertThat(setup.choice("Not checked")).isChecked();
    setup.continueStep();

    assertThat(setup.heading("Unlock")).isVisible();
    VirtualAuthenticator authenticator = VirtualAuthenticator.attach(page);
    setup.addPasskey();
    assertThat(page.getByText("Added", new Page.GetByTextOptions().setExact(true))).isVisible();
    assertEquals(1, authenticator.credentialCount());
    setup.finish();

    assertThat(page).hasURL(Pattern.compile(".*/#/clusters$"));
    assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Clusters")))
        .isVisible();
    // The first account lands in the shell with no cluster yet: asked to add the first one.
    assertThat(heading(page, "Connect to your first cluster")).isVisible();
    assertThat(page.getByRole(AriaRole.STATUS)).containsText("Setup is not finished");
    assertThat(page.getByText("No clusters yet")).isVisible();
  }

  private static Locator heading(Page page, String name) {
    return page.getByRole(
        AriaRole.HEADING, new Page.GetByRoleOptions().setName(name).setExact(true));
  }
}
