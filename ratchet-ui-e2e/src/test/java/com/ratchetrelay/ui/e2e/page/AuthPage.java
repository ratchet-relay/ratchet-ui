package com.ratchetrelay.ui.e2e.page;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/**
 * The pages outside the app: sign-in, registration, the mail links' pages, a limited session's
 * page. Everything by role and label.
 */
public final class AuthPage {

  private final Page page;

  /**
   * @param page the page
   */
  public AuthPage(Page page) {
    this.page = page;
  }

  /**
   * @param name the page's title
   * @return its heading
   */
  public Locator heading(String name) {
    return page.getByRole(
        AriaRole.HEADING, new Page.GetByRoleOptions().setName(name).setExact(true).setLevel(1));
  }

  /**
   * Fills a field.
   *
   * @param label its label
   * @param value what to type
   */
  public void fill(String label, String value) {
    page.getByLabel(label, new Page.GetByLabelOptions().setExact(true)).fill(value);
  }

  /**
   * Clicks a button.
   *
   * @param name its name
   */
  public void click(String name) {
    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true))
        .click();
  }

  /**
   * Follows a link.
   *
   * @param name its name
   */
  public void follow(String name) {
    page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(name).setExact(true)).click();
  }

  /**
   * Signs in with the e-mail and password form.
   *
   * @param email the address
   * @param password the password
   */
  public void signIn(String email, String password) {
    fill("Email", email);
    fill("Password", password);
    click("Sign in");
  }

  /**
   * @return the signed-in app's main navigation
   */
  public Locator mainNavigation() {
    return page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Main"));
  }
}
