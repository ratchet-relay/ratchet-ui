package com.ratchetrelay.ui.e2e.support;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.RequestOptions;

/**
 * Calls to the application's REST API from a page's browser context, with its cookies (session and
 * CSRF token): for what a test sets up or checks without going through the screens.
 */
public final class AppApi {

  private static final String CSRF_COOKIE = "XSRF-TOKEN";
  private static final String CSRF_HEADER = "X-XSRF-TOKEN";

  private AppApi() {}

  /**
   * Sends a JSON body with {@code POST}, with the CSRF token from the context's cookie. The page
   * must have loaded the app first, which sets the cookie.
   *
   * @param page the page whose context sends it
   * @param path the path, such as {@code /api/setup/session}
   * @param body the body, sent as JSON
   * @return the answer
   */
  public static APIResponse post(Page page, String path, Object body) {
    RequestOptions request = RequestOptions.create().setHeader(CSRF_HEADER, csrf(page));
    return page.request().post(path, request.setData(body));
  }

  /**
   * Sends a JSON body with {@code PUT}, with the CSRF token from the context's cookie.
   *
   * @param page the page whose context sends it
   * @param path the path
   * @param body the body, sent as JSON
   * @return the answer
   */
  public static APIResponse put(Page page, String path, Object body) {
    RequestOptions request = RequestOptions.create().setHeader(CSRF_HEADER, csrf(page));
    return page.request().put(path, request.setData(body));
  }

  private static String csrf(Page page) {
    return page.context().cookies().stream()
        .filter(c -> c.name.equals(CSRF_COOKIE))
        .map(c -> c.value)
        .findFirst()
        .orElseThrow(() -> new IllegalStateException("no CSRF cookie: open the app first"));
  }
}
