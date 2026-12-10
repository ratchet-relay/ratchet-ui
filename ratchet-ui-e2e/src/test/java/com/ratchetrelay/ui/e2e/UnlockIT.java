package com.ratchetrelay.ui.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.TestMail;
import com.ratchetrelay.ui.e2e.page.AuthPage;
import com.ratchetrelay.ui.e2e.page.LockPage;
import com.ratchetrelay.ui.e2e.support.ApiSetup;
import com.ratchetrelay.ui.e2e.support.Chromium;
import com.ratchetrelay.ui.e2e.support.RunningApp;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Unlocking the session's keys after setup (done through the API). A password sign-in leaves them
 * locked: the shell says so; a call that meets them locked waits for the unlock dialog and runs
 * again; the top bar locks them.
 */
class UnlockIT {

  /** The backend's answer when the keys are locked, as {@code ApiExceptionHandler} writes it. */
  private static final String LOCKED =
      """
      {"type":"about:blank","title":"Locked","status":423,
       "detail":"unlock with your passphrase first","instance":"/api/session","reason":"locked",
       "unlockWith":["passphrase"]}
      """;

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
  void aCallThatMeetsLockedKeysRunsAgainOnceUnlocked() {
    Page page = CHROMIUM.page();
    LockPage lock = signIn(page);
    // The next GET /api/session (the reload's boot) answers as locked keys do; the rerun goes on.
    AtomicInteger sessions = new AtomicInteger();
    page.route("**/api/session", route -> answerLockedOnce(route, sessions));

    page.reload();

    assertThat(lock.dialog()).isVisible();
    assertThat(lock.dialog()).containsText("the request that was waiting runs");
    lock.unlockWithPassphrase(ApiSetup.PASSPHRASE);
    assertThat(lock.dialog()).isHidden();
    assertThat(new AuthPage(page).mainNavigation()).isVisible();
    assertThat(lock.lockedNotice()).isHidden();
    assertThat(lock.lockButton()).isVisible();
    assertEquals(2, sessions.get());
  }

  @Test
  void theTopBarLocksAndTheNoticeUnlocks() {
    Page page = CHROMIUM.page();
    LockPage lock = signIn(page);

    lock.noticeUnlock().click();
    lock.unlockWithPassphrase(ApiSetup.PASSPHRASE);
    assertThat(lock.lockedNotice()).isHidden();
    lock.lockButton().click();

    assertThat(lock.lockedNotice()).isVisible();
    assertThat(lock.unlockButton()).isVisible();
    // The backend locked them too: a new start finds them locked.
    page.reload();
    assertThat(lock.lockedNotice()).isVisible();
    lock.unlockButton().click();
    lock.unlockWithPassphrase(ApiSetup.PASSPHRASE);
    assertThat(lock.lockButton()).isVisible();
  }

  /** Signs the first account in by password: the shell shows its keys locked. */
  private static LockPage signIn(Page page) {
    AuthPage auth = new AuthPage(page);
    LockPage lock = new LockPage(page);
    page.navigate("/#/sign-in");
    auth.signIn(ApiSetup.FIRST, ApiSetup.PASSWORD);
    assertThat(auth.mainNavigation()).isVisible();
    assertThat(lock.lockedNotice()).isVisible();
    assertThat(lock.unlockButton()).isVisible();
    return lock;
  }

  private static void answerLockedOnce(Route route, AtomicInteger sessions) {
    if (sessions.getAndIncrement() > 0) {
      route.resume();
      return;
    }

    route.fulfill(
        new Route.FulfillOptions()
            .setStatus(423)
            .setContentType("application/problem+json")
            .setBody(LOCKED));
  }
}
