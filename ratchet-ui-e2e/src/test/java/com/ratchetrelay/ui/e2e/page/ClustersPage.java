package com.ratchetrelay.ui.e2e.page;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import java.nio.file.Path;
import java.util.regex.Pattern;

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
   * @param name a radio button's label
   * @return the radio button
   */
  public Locator radio(String name) {
    return page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName(name).setExact(true));
  }

  /**
   * @param name a tab's name
   * @return the tab
   */
  public Locator tab(String name) {
    return page.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName(name).setExact(true));
  }

  /**
   * @param name a tab's name
   * @return the panel the tab shows
   */
  public Locator tabPanel(String name) {
    return page.getByRole(
        AriaRole.TABPANEL, new Page.GetByRoleOptions().setName(name).setExact(true));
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
   * @param name a card's title, such as {@code Certificate signing request}
   * @return its heading
   */
  public Locator section(String name) {
    return page.getByRole(
        AriaRole.HEADING, new Page.GetByRoleOptions().setName(name).setExact(true));
  }

  /**
   * @param name a section of the sidebar, such as {@code Admin}
   * @return its heading
   */
  public Locator navigationSection(String name) {
    return page.getByRole(AriaRole.COMPLEMENTARY)
        .getByRole(AriaRole.HEADING, new Locator.GetByRoleOptions().setName(name).setExact(true));
  }

  /**
   * @return the command Intermediate CA shows to sign the waiting key's CSR
   */
  public Locator signingCommand() {
    return page.getByText(Pattern.compile("^rr_certgen intermediate "));
  }

  /**
   * Opens the cluster switcher.
   *
   * @return its menu
   */
  public Locator openSwitcher() {
    // Its text is the chosen cluster or "Choose a cluster": it is the sidebar's one menu button.
    page.getByRole(AriaRole.COMPLEMENTARY).locator("button[aria-haspopup=menu]").click();
    return page.getByRole(AriaRole.MENU);
  }

  private Locator field(String label) {
    return page.getByLabel(label, new Page.GetByLabelOptions().setExact(true));
  }
}
