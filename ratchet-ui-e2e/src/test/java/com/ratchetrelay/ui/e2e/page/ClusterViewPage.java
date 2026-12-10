package com.ratchetrelay.ui.e2e.page;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/**
 * A cluster's own pages under {@code /c/:id} (Overview, Nodes, Groups, Cluster settings, Topics and
 * a topic), their dialogs, and the sidebar's Your access box. Everything by role and label.
 */
public final class ClusterViewPage {

  private final Page page;

  /**
   * @param page the page
   */
  public ClusterViewPage(Page page) {
    this.page = page;
  }

  /**
   * @param name a table's or a card's title, such as {@code Nodes} or {@code Your rights}
   * @return that section
   */
  public Locator section(String name) {
    return page.getByRole(
        AriaRole.REGION, new Page.GetByRoleOptions().setName(name).setExact(true));
  }

  /**
   * @param cluster the cluster's name
   * @return the sidebar's Your access box for it
   */
  public Locator access(String cluster) {
    return section("Your access to " + cluster);
  }

  /**
   * Opens a page of the cluster from the sidebar's Cluster section.
   *
   * @param name the entry, such as {@code Nodes}
   */
  public void go(String name) {
    page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Main"))
        .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName(name).setExact(true))
        .click();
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
   * @param name the button's name, such as {@code Create topic}
   * @return that button on the page
   */
  public Locator button(String name) {
    return page.getByRole(
        AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
  }

  /**
   * @param title a form dialog's title, such as {@code Create topic}
   * @return that dialog
   */
  public Locator dialog(String title) {
    return page.getByRole(
        AriaRole.DIALOG, new Page.GetByRoleOptions().setName(title).setExact(true));
  }

  /**
   * @param title a confirm dialog's question, such as {@code Drop orders.eu.returns?}
   * @return that dialog
   */
  public Locator confirm(String title) {
    return page.getByRole(
        AriaRole.ALERTDIALOG, new Page.GetByRoleOptions().setName(title).setExact(true));
  }

  /**
   * @param text a text shown exactly, such as a toast's title or line
   * @return it
   */
  public Locator text(String text) {
    return page.getByText(text, new Page.GetByTextOptions().setExact(true));
  }
}
