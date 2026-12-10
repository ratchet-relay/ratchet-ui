package com.ratchetrelay.ui.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.TestMail;
import com.ratchetrelay.ui.e2e.page.AccountPage;
import com.ratchetrelay.ui.e2e.page.AuthPage;
import com.ratchetrelay.ui.e2e.page.LockPage;
import com.ratchetrelay.ui.e2e.support.ApiSetup;
import com.ratchetrelay.ui.e2e.support.Chromium;
import com.ratchetrelay.ui.e2e.support.RunningApp;
import com.ratchetrelay.ui.e2e.support.VirtualAuthenticator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The account page after setup (done through the API), against the real backend: a passphrase
 * change in a locked session meets a real 423, waits for the unlock, then runs; a passkey is added
 * in Chromium's virtual authenticator, renamed and removed.
 */
class AccountIT {

  private static final String NEW_PASSPHRASE = "another passphrase long enough";

  @RegisterExtension static final RunningApp APP = new RunningApp();

  @RegisterExtension static final Chromium CHROMIUM = new Chromium(APP);

  private static TestMail mail;
  private static FakeOidcProvider idp;
  private static boolean installed;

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
    }
  }

  @Test
  void aPassphraseChangeWhileLockedRunsOnceUnlocked() {
    Page page = CHROMIUM.page();
    LockPage lock = signInLocked(page);
    AccountPage account = new AccountPage(page);
    account.open("/sign-in");

    changePassphrase(account, NEW_PASSPHRASE);
    // The backend refused it as locked: the unlock dialog asks, then the change runs.
    lock.unlockWithPassphrase(ApiSetup.PASSPHRASE);

    assertThat(account.toast("Passphrase changed")).isVisible();
    assertThat(lock.lockButton()).isVisible();
    // The new passphrase unlocks, the old one no longer does.
    lock.lockButton().click();
    lock.unlockButton().click();
    lock.unlockWithPassphrase(ApiSetup.PASSPHRASE);
    assertThat(lock.dialog()).containsText("That passphrase does not unlock your keys.");
    lock.unlockWithPassphrase(NEW_PASSPHRASE);
    assertThat(lock.lockButton()).isVisible();
    // Back to the first, for the other tests (unlocked now: no 423).
    changePassphrase(account, ApiSetup.PASSPHRASE);
    assertThat(account.toast("Passphrase changed")).isVisible();
  }

  @Test
  void aPasskeyIsAddedRenamedAndRemoved() {
    Page page = CHROMIUM.page();
    VirtualAuthenticator authenticator = VirtualAuthenticator.attach(page);
    signInLocked(page);
    AccountPage account = new AccountPage(page);
    LockPage lock = new LockPage(page);
    account.open("/sign-in");

    account.button("Add passkey").click();
    Locator add = account.dialog("Add passkey");
    AccountPage.fill(add, "Name", "Work laptop");
    AccountPage.click(add, "Add passkey");
    // Locked: the first ceremony's call waits for the unlock.
    lock.unlockWithPassphrase(ApiSetup.PASSPHRASE);

    assertThat(account.toast("Passkey added")).isVisible();
    assertThat(account.cell("Work laptop")).isVisible();
    assertEquals(1, authenticator.credentialCount());
    account.rowAction("Work laptop", "Rename");
    Locator rename = account.dialog("Rename passkey");
    AccountPage.fill(rename, "Name", "Desk laptop");
    AccountPage.click(rename, "Rename");
    assertThat(account.cell("Desk laptop")).isVisible();
    account.rowAction("Desk laptop", "Remove");
    Locator remove = account.dialog("Remove passkey");
    assertThat(remove).containsText("You can still unlock with your passphrase.");
    AccountPage.click(remove, "Remove passkey");
    assertThat(account.toast("Passkey removed")).isVisible();
    assertThat(account.cell("Desk laptop")).isHidden();
  }

  /** Signs the first account in by password and skips the unlock step: the app opens locked. */
  private static LockPage signInLocked(Page page) {
    AuthPage auth = new AuthPage(page);
    LockPage lock = new LockPage(page);
    page.navigate("/#/sign-in");
    auth.signIn(ApiSetup.FIRST, ApiSetup.PASSWORD);
    lock.skipUnlockStep();
    assertThat(lock.unlockButton()).isVisible();
    return lock;
  }

  private static void changePassphrase(AccountPage account, String passphrase) {
    account.button("Change passphrase").click();
    Locator dialog = account.dialog("Change passphrase");
    AccountPage.fill(dialog, "New passphrase", passphrase);
    AccountPage.fill(dialog, "Confirm passphrase", passphrase);
    AccountPage.click(dialog, "Change passphrase");
  }
}
