package com.ratchetrelay.ui.e2e.support;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Tracing;
import java.nio.file.Path;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.AfterTestExecutionCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Chromium through Playwright for a test class: one browser for the class, and for each test a
 * fresh context (no cookies, no storage) and page at the application's address, so {@code
 * page.navigate("/")} opens the app. A failed test leaves its trace and a screenshot under {@code
 * target/e2e-traces/<class>/} (open the trace with Playwright's trace viewer). Headless unless
 * {@code -De2e.headed=true}. Register it as a static field with {@code @RegisterExtension}.
 */
public final class Chromium
    implements BeforeAllCallback,
        BeforeEachCallback,
        AfterTestExecutionCallback,
        AfterEachCallback,
        AfterAllCallback {

  private final RunningApp app;

  private Playwright playwright;
  private Browser browser;
  private BrowserContext context;
  private Page page;
  private BrowserContext other;

  /**
   * @param app the application the pages open
   */
  public Chromium(RunningApp app) {
    this.app = app;
  }

  /**
   * @return the current test's page
   */
  public Page page() {
    return page;
  }

  /**
   * A page in a second context (its own cookies) on another address, taking any certificate: the
   * app after the TLS step's switch to HTTPS, with a test certificate. Closed after the test.
   *
   * @param baseUrl the address, such as {@code https://localhost:8443}
   * @return the page
   */
  public Page pageAt(String baseUrl) {
    if (other != null) {
      other.close();
    }

    other =
        browser.newContext(
            new Browser.NewContextOptions().setBaseURL(baseUrl).setIgnoreHTTPSErrors(true));
    return other.newPage();
  }

  @Override
  public void beforeAll(ExtensionContext extension) {
    BrowserType.LaunchOptions launch =
        new BrowserType.LaunchOptions().setHeadless(!Boolean.getBoolean("e2e.headed"));
    playwright = Playwright.create();
    browser = playwright.chromium().launch(launch);
  }

  @Override
  public void beforeEach(ExtensionContext extension) {
    context = browser.newContext(new Browser.NewContextOptions().setBaseURL(app.baseUrl()));
    context.tracing().start(new Tracing.StartOptions().setScreenshots(true).setSnapshots(true));
    page = context.newPage();
  }

  /** Keeps the trace and a screenshot of a failed test; drops the trace of a passed one. */
  @Override
  public void afterTestExecution(ExtensionContext extension) {
    if (extension.getExecutionException().isEmpty()) {
      context.tracing().stop();
      return;
    }

    Path dir = E2eFiles.traces(extension.getRequiredTestClass().getSimpleName());
    String test = extension.getRequiredTestMethod().getName();
    context.tracing().stop(new Tracing.StopOptions().setPath(dir.resolve(test + ".zip")));
    page.screenshot(new Page.ScreenshotOptions().setPath(dir.resolve(test + ".png")));
  }

  @Override
  public void afterEach(ExtensionContext extension) {
    context.close();

    if (other != null) {
      other.close();
      other = null;
    }
  }

  @Override
  public void afterAll(ExtensionContext extension) {
    if (playwright != null) {
      playwright.close();
    }
  }
}
