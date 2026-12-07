package com.ratchetrelay.ui.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.RunningUi;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The OpenAPI document: served only when turned on, and equal to the copy committed in the frontend
 * module ({@code ratchet-ui-frontend/openapi.json}), which the frontend builds its API types from.
 * The frontend is built before the backend, so it cannot take the document from this build: a
 * change to the API fails here until the copy is rewritten with {@code -Dopenapi.write=true} (and
 * committed with the change). The comparison leaves out {@code info.version}, the application's
 * version, so a release or a version bump alone needs no new copy.
 */
class OpenApiDocumentTest {

  /** The committed copy, from this module's directory (the tests' working directory). */
  private static final Path COMMITTED = Path.of("..", "ratchet-ui-frontend", "openapi.json");

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @TempDir Path temp;

  @Test
  void offByDefault() {
    try (RunningUi ui = RunningUi.start(temp.resolve("off"))) {
      assertEquals(404, ui.get("/v3/api-docs").status());
      assertEquals(404, ui.get("/swagger-ui/index.html").status());
    }
  }

  @Test
  void theCommittedCopyIsCurrent() throws IOException {
    Map<String, String> on = Map.of("ratchet.ui.api-docs.enabled", "true");

    try (RunningUi ui = RunningUi.start(temp.resolve("on"), on)) {
      RunningUi.Reply document = RunningUi.expect(200, ui.get("/v3/api-docs"));
      String served = document.body().strip() + "\n";
      assertEquals(200, ui.get("/swagger-ui/index.html").status());

      if (Boolean.getBoolean("openapi.write")) {
        Files.writeString(COMMITTED, served, StandardCharsets.UTF_8);
      }

      assertTrue(Files.exists(COMMITTED), "no " + COMMITTED + ": run with -Dopenapi.write=true");
      assertEquals(
          withoutVersion(Files.readString(COMMITTED, StandardCharsets.UTF_8)),
          withoutVersion(served),
          "the API changed: rewrite the committed document with -Dopenapi.write=true");
    }
  }

  /** The document as a tree, without {@code info.version}. */
  private static JsonNode withoutVersion(String document) {
    JsonNode tree = JSON.readTree(document);
    ((ObjectNode) tree.get("info")).remove("version");
    return tree;
  }
}
