package com.ratchetrelay.ui.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Page;
import com.ratchetrelay.ui.TestPostgres;
import com.ratchetrelay.ui.e2e.page.SetupPage;
import com.ratchetrelay.ui.e2e.support.AppApi;
import com.ratchetrelay.ui.e2e.support.Chromium;
import com.ratchetrelay.ui.e2e.support.RunningApp;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The packaged jar started with nothing under the default names: the wizard is given the names of
 * the variables holding the database and the master key, and writes them beside the jar.
 */
class SetupVariablesIT {

  private static final String KEY = "q83vEjRWeJq83vEjRWeJq83vEjRWeJq83vEjRWeJq8M=";

  @RegisterExtension
  static final RunningApp APP =
      RunningApp.withNamedVariables(
          Map.of(
              "CORP_DB_URL", TestPostgres.newDatabase(),
              "CORP_DB_USER", TestPostgres.username(),
              "CORP_DB_PASS", TestPostgres.password(),
              "CORP_MK", KEY));

  @RegisterExtension static final Chromium CHROMIUM = new Chromium(APP);

  @Test
  void theWizardNamesTheVariablesAndWritesThemBesideTheJar() throws IOException {
    Page page = CHROMIUM.page();
    SetupPage.openFromRoot(page);
    assertEquals(
        204, AppApi.post(page, "/api/setup/session", Map.of("token", APP.setupToken())).status());

    APIResponse database =
        AppApi.post(
            page,
            "/api/setup/database",
            Map.of("url", "CORP_DB_URL", "username", "CORP_DB_USER", "password", "CORP_DB_PASS"));
    assertEquals(200, database.status(), database.text());
    APIResponse key = AppApi.post(page, "/api/setup/master-key", Map.of("variable", "CORP_MK"));
    assertEquals(200, key.status(), key.text());
    APIResponse bound = AppApi.put(page, "/api/setup/master-key", Map.of("keyStored", true));
    assertEquals(200, bound.status(), bound.text());

    String file = Files.readString(APP.configFile());
    assertTrue(file.contains("url: \"${CORP_DB_URL:}\""), file);
    assertTrue(file.contains("master-key: \"${CORP_MK:}\""), file);
    assertFalse(file.contains(KEY), "names only");
  }
}
