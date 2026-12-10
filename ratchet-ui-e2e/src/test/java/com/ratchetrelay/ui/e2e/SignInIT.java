package com.ratchetrelay.ui.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.microsoft.playwright.Page;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.TestMail;
import com.ratchetrelay.ui.e2e.page.AuthPage;
import com.ratchetrelay.ui.e2e.page.LockPage;
import com.ratchetrelay.ui.e2e.support.ApiSetup;
import com.ratchetrelay.ui.e2e.support.Chromium;
import com.ratchetrelay.ui.e2e.support.RunningApp;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Signing in after setup (done through the API): a provider, a registration that confirms its
 * address and waits for approval, a password reset by mail. Approval is a database update: it needs
 * a UI admin, which only a cluster's certificate proves.
 */
class SignInIT {

  private static final String NEW_PASSWORD = "Another-Long-Password-2";
  private static final String APPROVE = "UPDATE app_user SET state = 'active' WHERE email = ?";

  @RegisterExtension static final RunningApp APP = new RunningApp();

  @RegisterExtension static final Chromium CHROMIUM = new Chromium(APP);

  private static TestMail mail;
  private static FakeOidcProvider idp;
  private static boolean installed;
  private static int mails;

  @BeforeAll
  static void startServers() {
    mail = TestMail.start();
    idp = FakeOidcProvider.start();
  }

  @AfterAll
  static void stopServers() {
    mail.close();
    idp.close();
  }

  @BeforeEach
  void install() {
    if (!installed) {
      ApiSetup.run(CHROMIUM.page(), APP, mail, idp);
      installed = true;
      mails = ApiSetup.MAILS;
    }
  }

  @Test
  void aProviderSignInGoesWhereItWasGoingOnceApproved() {
    Page page = CHROMIUM.page();
    AuthPage auth = new AuthPage(page);
    idp.nextUser(FakeOidcProvider.User.of("sso-eve", "eve@corp.example", true));
    page.navigate("/#/clusters");
    assertThat(auth.heading("Sign in")).isVisible();

    auth.follow("Sign in with Corp SSO");

    assertThat(auth.heading("Waiting for approval")).isVisible();
    assertEquals(1, APP.update(APPROVE, "eve@corp.example"));
    page.reload();
    assertThat(page).hasURL(Pattern.compile(".*/#/clusters$"));
    assertThat(auth.mainNavigation()).isVisible();
  }

  @Test
  void aRegistrationConfirmsItsAddressThenWaitsForApproval() {
    Page page = CHROMIUM.page();
    AuthPage auth = new AuthPage(page);
    page.navigate("/#/sign-in");
    auth.follow("Create an account");
    assertThat(auth.heading("Create an account")).isVisible();
    auth.fill("Email", "dana@corp.example");
    auth.fill("Password", NEW_PASSWORD);
    auth.fill("Confirm password", NEW_PASSWORD);

    auth.click("Create account");

    assertThat(auth.heading("Check your email")).isVisible();
    auth.click("Send the link again");
    assertThat(page.getByText("Links go out at most once a minute")).isVisible();
    String token = TestMail.token(mail.last(++mails, "dana@corp.example"));
    page.navigate("/#/confirm-email?token=" + token);
    assertThat(page).hasURL(Pattern.compile(".*/#/confirm-email$"));
    auth.click("Confirm address");
    assertThat(page.getByText("Address confirmed")).isVisible();
    auth.follow("Continue");
    assertThat(auth.heading("Waiting for approval")).isVisible();
    assertEquals(1, APP.update(APPROVE, "dana@corp.example"));
    page.reload();
    assertThat(auth.mainNavigation()).isVisible();
  }

  @Test
  void aForgottenPasswordIsResetByMail() {
    Page page = CHROMIUM.page();
    AuthPage auth = new AuthPage(page);
    page.navigate("/#/sign-in");
    auth.follow("Forgot password?");
    assertThat(auth.heading("Reset your password")).isVisible();
    auth.fill("Email", ApiSetup.FIRST);

    auth.click("Send reset link");

    assertThat(page.getByText("Link sent")).isVisible();
    String token = TestMail.token(mail.last(++mails, ApiSetup.FIRST));
    page.navigate("/#/reset-password?token=" + token);
    assertThat(page).hasURL(Pattern.compile(".*/#/reset-password$"));
    auth.fill("New password", NEW_PASSWORD);
    auth.fill("Confirm new password", NEW_PASSWORD);
    auth.click("Set password");
    assertThat(page.getByText("Password set")).isVisible();
    // The notice that the password was reset.
    mail.last(++mails, ApiSetup.FIRST);
    auth.follow("Sign in");
    assertThat(auth.heading("Sign in")).isVisible();
    auth.signIn(ApiSetup.FIRST, NEW_PASSWORD);
    // The first account has a passphrase: its sign-in ends with the unlock step.
    LockPage lock = new LockPage(page);
    assertThat(lock.unlockStep()).isVisible();
    lock.skipUnlockStep();
    assertThat(auth.mainNavigation()).isVisible();
  }
}
