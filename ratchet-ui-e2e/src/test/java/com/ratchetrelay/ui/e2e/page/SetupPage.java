package com.ratchetrelay.ui.e2e.page;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import java.util.regex.Pattern;

/**
 * The setup wizard ({@code /#/setup/...}), where a fresh install starts: one screen per step, the
 * step's title as its heading, Back and the step's action in its footer.
 */
public final class SetupPage {

  private static final Pattern REQUIREMENTS = Pattern.compile(".*/#/setup/requirements$");

  private final Page page;

  private SetupPage(Page page) {
    this.page = page;
  }

  /**
   * Opens the app at its root, as a person would, and expects it to land on the first step.
   *
   * @param page a page at the application's address
   * @return the setup wizard
   */
  public static SetupPage openFromRoot(Page page) {
    page.navigate("/");
    assertThat(page).hasURL(REQUIREMENTS);
    return new SetupPage(page);
  }

  /**
   * @param title a step's title, such as {@code Environment}
   * @return that step's heading
   */
  public Locator heading(String title) {
    return page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName(title).setLevel(1));
  }

  /** Requirements: checks "I have these ready" and starts. */
  public void start() {
    page.getByRole(AriaRole.CHECKBOX, new Page.GetByRoleOptions().setName("I have these ready"))
        .click();
    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start")).click();
  }

  /**
   * Setup token: pastes the token and continues.
   *
   * @param token the token from the app's log
   */
  public void enterToken(String token) {
    page.getByRole(AriaRole.TEXTBOX, new Page.GetByRoleOptions().setName("Setup token"))
        .fill(token);
    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Continue")).click();
  }
}
