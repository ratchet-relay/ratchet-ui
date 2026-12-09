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

  /** The step's primary action, Continue, at the right of the footer. */
  public void continueStep() {
    button("Continue").click();
  }

  /** Master key: confirms a copy is kept and binds the key. */
  public void bindMasterKey() {
    page.getByRole(
            AriaRole.CHECKBOX,
            new Page.GetByRoleOptions().setName("I keep a copy of this key outside this host"))
        .click();
    continueStep();
  }

  /** Authentication: turns local accounts on. */
  public void turnOnLocalAccounts() {
    Locator local =
        page.getByRole(AriaRole.SWITCH, new Page.GetByRoleOptions().setName("Local accounts"));
    local.click();
    assertThat(local).isChecked();
  }

  /**
   * Email: tries a mail server on this host, with no TLS and no sign-in, and sends the code.
   *
   * @param port its SMTP port on 127.0.0.1
   * @param from the from address
   * @param testTo where the code goes
   */
  public void sendMailCode(int port, String from, String testTo) {
    page.getByLabel("Host", new Page.GetByLabelOptions().setExact(true)).fill("127.0.0.1");
    page.getByLabel("Port").fill(Integer.toString(port));
    page.getByLabel("Security").selectOption("none");
    page.getByLabel("From").fill(from);
    page.getByLabel("Send the test code to").fill(testTo);
    button("Save and send code").click();
  }

  /**
   * Email: types the code from the check mail and confirms it.
   *
   * @param code the code
   */
  public void confirmMailCode(String code) {
    page.getByLabel("Code", new Page.GetByLabelOptions().setExact(true)).fill(code);
    button("Confirm code").click();
  }

  /**
   * First account: fills the local account form and creates the account.
   *
   * @param userName the user name
   * @param email the email address
   * @param password the password, typed twice
   */
  public void createLocalAccount(String userName, String email, String password) {
    page.getByLabel("User name").fill(userName);
    page.getByLabel("Email", new Page.GetByLabelOptions().setExact(true)).fill(email);
    page.getByLabel("Password", new Page.GetByLabelOptions().setExact(true)).fill(password);
    page.getByLabel("Confirm password").fill(password);
    button("Create account").click();
  }

  /**
   * A card of a choice step (Registration, Recovery), by its title.
   *
   * @param title the card's title: plain words (it starts a pattern the browser reads)
   * @return the card, a radio button
   */
  public Locator choice(String title) {
    return page.getByRole(
        AriaRole.RADIO, new Page.GetByRoleOptions().setName(Pattern.compile("^" + title + " ")));
  }

  /** Unlock: adds a passkey (the page's authenticator answers both ceremonies). */
  public void addPasskey() {
    button("Add a passkey").click();
  }

  /** Unlock: ends setup mode. */
  public void finish() {
    button("Finish setup").click();
  }

  private Locator button(String name) {
    return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name));
  }
}
