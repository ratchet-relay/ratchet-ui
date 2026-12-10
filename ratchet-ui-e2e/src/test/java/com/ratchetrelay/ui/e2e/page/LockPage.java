package com.ratchetrelay.ui.e2e.page;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/**
 * The session's lock: the unlock step that ends a sign-in, the top bar's lock button, and the
 * unlock dialog. Everything by role and label.
 */
public final class LockPage {

  private final Page page;

  /**
   * @param page the page
   */
  public LockPage(Page page) {
    this.page = page;
  }

  /**
   * @return the heading of the unlock step that ends a sign-in whose keys are locked
   */
  public Locator unlockStep() {
    return page.getByRole(
        AriaRole.HEADING, new Page.GetByRoleOptions().setName("Unlock your keys"));
  }

  /**
   * Unlocks on the unlock step with the passphrase.
   *
   * @param passphrase the passphrase
   */
  public void unlockStepWithPassphrase(String passphrase) {
    page.getByLabel("Passphrase", new Page.GetByLabelOptions().setExact(true)).fill(passphrase);
    button("Unlock with passphrase").click();
  }

  /** Skips the unlock step: the app opens locked. */
  public void skipUnlockStep() {
    button("Skip for now").click();
  }

  /**
   * @return the top bar's button while the session is unlocked
   */
  public Locator lockButton() {
    return button("Lock session");
  }

  /**
   * @return the top bar's button while the session is locked
   */
  public Locator unlockButton() {
    return button("Unlock session");
  }

  /**
   * @return the unlock dialog
   */
  public Locator dialog() {
    return page.getByRole(
        AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Unlock your session"));
  }

  /**
   * Unlocks in the open dialog with the passphrase.
   *
   * @param passphrase the passphrase
   */
  public void unlockWithPassphrase(String passphrase) {
    dialog()
        .getByLabel("Passphrase", new Locator.GetByLabelOptions().setExact(true))
        .fill(passphrase);
    dialog()
        .getByRole(
            AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName("Unlock with passphrase").setExact(true))
        .click();
  }

  private Locator button(String name) {
    return page.getByRole(
        AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
  }
}
