package com.ratchetrelay.ui.e2e.page;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/**
 * The account page: its tabs, the passkeys table and its row menus, the form dialogs. Everything by
 * role and label.
 */
public final class AccountPage {

  private final Page page;

  /**
   * @param page the page
   */
  public AccountPage(Page page) {
    this.page = page;
  }

  /**
   * Opens a tab by its address.
   *
   * @param tab the address after {@code /account}: empty, {@code /sign-in} or {@code /activity}
   */
  public void open(String tab) {
    page.navigate("/#/account" + tab);
  }

  /**
   * @param name the button's name
   * @return the button outside any dialog
   */
  public Locator button(String name) {
    return page.getByRole(
        AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
  }

  /**
   * @param title the dialog's title
   * @return the open dialog (a form or a confirm)
   */
  public Locator dialog(String title) {
    return page.locator("[role=dialog], [role=alertdialog]")
        .filter(new Locator.FilterOptions().setHasText(title));
  }

  /**
   * Fills a field of an open dialog.
   *
   * @param dialog the dialog
   * @param label the field's label
   * @param value what to type
   */
  public static void fill(Locator dialog, String label, String value) {
    dialog.getByLabel(label, new Locator.GetByLabelOptions().setExact(true)).fill(value);
  }

  /**
   * Clicks a button of an open dialog.
   *
   * @param dialog the dialog
   * @param name the button's name
   */
  public static void click(Locator dialog, String name) {
    dialog
        .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name).setExact(true))
        .click();
  }

  /**
   * Chooses an action in a table row's menu.
   *
   * @param row what the row is (the menu button's name ends with it)
   * @param action the menu item
   */
  public void rowAction(String row, String action) {
    button("Actions for " + row).click();
    page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName(action).setExact(true))
        .click();
  }

  /**
   * @param text the cell's text
   * @return the table cell
   */
  public Locator cell(String text) {
    return page.getByRole(AriaRole.CELL, new Page.GetByRoleOptions().setName(text).setExact(true));
  }

  /**
   * @param title the toast's title
   * @return the toast
   */
  public Locator toast(String title) {
    return page.getByText(title, new Page.GetByTextOptions().setExact(true));
  }
}
