package com.ratchetrelay.ui.e2e.page;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import java.nio.file.Path;

/**
 * The clusters directory, a cluster's page and its tabs, Connect to a new cluster, and the cluster
 * switcher. Everything by role and label.
 */
public final class ClustersPage {

  private final Page page;

  /**
   * @param page the page
   */
  public ClustersPage(Page page) {
    this.page = page;
  }

  /**
   * Opens a page of the app.
   *
   * @param path the address after {@code #}, such as {@code /clusters/add}
   */
  public void open(String path) {
    page.navigate("/#" + path);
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
    field(label).fill(value);
  }

  /**
   * Gives a file field a file.
   *
   * @param label its label
   * @param file the file
   */
  public void upload(String label, Path file) {
    field(label).setInputFiles(file);
  }

  /**
   * @param name a button's name
   * @return the button
   */
  public Locator button(String name) {
    return page.getByRole(
        AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
  }

  /**
   * @param name a link's name
   * @return the link
   */
  public Locator link(String name) {
    return page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(name).setExact(true));
  }

  /**
   * @param name a tab's name
   * @return the tab
   */
  public Locator tab(String name) {
    return page.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName(name).setExact(true));
  }

  /**
   * @param cluster a cluster's name
   * @return its row in the directory
   */
  public Locator row(String cluster) {
    return page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(cluster));
  }

  /**
   * @param text a text shown exactly, such as a toast's title or a value
   * @return it
   */
  public Locator text(String text) {
    return page.getByText(text, new Page.GetByTextOptions().setExact(true));
  }

  /**
   * Opens the cluster switcher.
   *
   * @return its menu
   */
  public Locator openSwitcher() {
    page.getByRole(AriaRole.COMPLEMENTARY)
        .getByRole(AriaRole.BUTTON)
        .filter(new Locator.FilterOptions().setHasText("of your clusters"))
        .click();
    return page.getByRole(AriaRole.MENU);
  }

  private Locator field(String label) {
    return page.getByLabel(label, new Page.GetByLabelOptions().setExact(true));
  }
}
