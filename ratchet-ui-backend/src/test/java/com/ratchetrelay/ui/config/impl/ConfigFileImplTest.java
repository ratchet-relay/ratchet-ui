package com.ratchetrelay.ui.config.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.model.setup.NotWritten;
import com.ratchetrelay.ui.model.setup.VariableSetting;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@link ConfigFileImpl}: where it is, what it holds, and when it cannot be written. */
public class ConfigFileImplTest {

  @TempDir Path temp;

  @Test
  void theFirstFolderOfTheAdditionalLocationElseTheJarsFolder() throws IOException {
    Path jar = temp.resolve("jar");
    Path etc = Files.createDirectories(temp.resolve("etc"));
    assertEquals(jar.resolve("ratchet-ui.yml"), ConfigFileImpl.locate(null, jar));
    assertEquals(
        etc.resolve("ratchet-ui.yml"),
        ConfigFileImpl.locate("classpath:/x/, optional:file:" + etc + "/", jar));
    assertEquals(
        etc.resolve("ratchet-ui.yml"),
        ConfigFileImpl.locate(etc.resolve("app.yml").toString(), jar));
    assertEquals(jar.resolve("ratchet-ui.yml"), ConfigFileImpl.locate("classpath:/only/", jar));
  }

  @Test
  void writtenAsNestedPlaceholdersAndReadBack() throws IOException {
    Path path = temp.resolve("ratchet-ui.yml");
    ConfigFileImpl file = new ConfigFileImpl(path);
    assertEquals(
        Optional.empty(),
        file.name(Map.of(VariableSetting.DB_PASSWORD, "ZXCV", VariableSetting.DB_URL, "ASDF")));
    assertEquals(Optional.empty(), file.name(Map.of(VariableSetting.MASTER_KEY, "MK_7731")));
    String text = Files.readString(path);
    assertTrue(
        text.endsWith(
            """
            ratchet:
              ui:
                db:
                  url: "${ASDF:}"
                  password: "${ZXCV:}"
                master-key: "${MK_7731:}"
            """),
        text);
    assertTrue(text.startsWith("# Written by Ratchet UI's setup wizard"), text);
    ConfigFileImpl again = new ConfigFileImpl(path);
    assertEquals(Optional.of("ASDF"), again.variable(VariableSetting.DB_URL));
    assertEquals(Optional.of("MK_7731"), again.variable(VariableSetting.MASTER_KEY));
    assertEquals(Optional.empty(), again.variable(VariableSetting.DB_USERNAME));
    assertEquals(text, again.text());
  }

  @Test
  void aMissingFolderIsSaidAndTheNamesKept() {
    ConfigFileImpl file = new ConfigFileImpl(temp.resolve("nowhere/ratchet-ui.yml"));
    assertEquals(
        Optional.of(NotWritten.NO_FOLDER), file.name(Map.of(VariableSetting.DB_URL, "ASDF")));
    assertEquals(Optional.of(NotWritten.NO_FOLDER), file.notWritten());
    assertEquals(Optional.of("ASDF"), file.variable(VariableSetting.DB_URL));
    assertTrue(file.text().contains("url: \"${ASDF:}\""));
  }
}
