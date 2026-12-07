package com.ratchetrelay.ui.e2e.page;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import java.util.regex.Pattern;

/**
 * The setup page ({@code /#/setup}), where a fresh install starts. F2 fills it; today it is a
 * placeholder with its heading.
 */
public final class SetupPage {

  private static final Pattern ADDRESS = Pattern.compile(".*/#/setup$");

  private final Page page;

  private SetupPage(Page page) {
    this.page = page;
  }

  /**
   * Opens the app at its root, as a person would, and expects it to land on this page.
   *
   * @param page a page at the application's address
   * @return the setup page
   */
  public static SetupPage openFromRoot(Page page) {
    page.navigate("/");
    assertThat(page).hasURL(ADDRESS);
    return new SetupPage(page);
  }

  /**
   * @return the page's main heading
   */
  public Locator heading() {
    return page.getByRole(
        AriaRole.HEADING, new Page.GetByRoleOptions().setName("Setup").setLevel(1));
  }
}
