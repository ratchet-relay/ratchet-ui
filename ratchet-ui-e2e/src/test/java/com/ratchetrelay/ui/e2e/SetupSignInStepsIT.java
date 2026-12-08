package com.ratchetrelay.ui.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Page;
import com.ratchetrelay.ui.TestMail;
import com.ratchetrelay.ui.e2e.page.SetupPage;
import com.ratchetrelay.ui.e2e.support.Chromium;
import com.ratchetrelay.ui.e2e.support.RunningApp;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The wizard's sign-in steps on a fresh install: local accounts on, mail proved by the code it
 * sends, then the first account made with a local password.
 */
class SetupSignInStepsIT {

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
  void localAccountsWithMailMakeTheFirstAccount() {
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
    setup.createLocalAccount("ana.ruiz", ADDRESS, "a long enough password");
    assertThat(
            page.getByText(
                "You finish setup with this account.", new Page.GetByTextOptions().setExact(false)))
        .isVisible();
    setup.continueStep();

    assertThat(setup.heading("Registration")).isVisible();
  }
}
