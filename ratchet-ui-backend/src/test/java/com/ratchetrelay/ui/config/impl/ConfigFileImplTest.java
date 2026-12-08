package com.ratchetrelay.ui.config.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.exception.ConfigFileException;
import com.ratchetrelay.ui.model.setup.VariableSetting;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@link ConfigFileImpl}: where the operator's file is, what it holds as written. */
public class ConfigFileImplTest {

  @TempDir Path temp;

  @Test
  void theFileTheAdditionalLocationNames() {
    Path file = temp.resolve("ratchet-ui.yml");
    assertEquals(file, ConfigFileImpl.locate(file.toString()));
    assertEquals(file, ConfigFileImpl.locate("file:" + file));
    assertEquals(file, ConfigFileImpl.locate(" optional:file:" + file + " "));
  }

  @Test
  void noneSeveralOrAFolderIsRefused() {
    assertTrue(refused(() -> ConfigFileImpl.locate(null)).contains("is not set"));
    assertTrue(refused(() -> ConfigFileImpl.locate(" ")).contains("is not set"));
    assertTrue(refused(() -> ConfigFileImpl.locate("file:/a.yml,file:/b.yml")).contains("several"));
    String folder = refused(() -> ConfigFileImpl.locate("file:" + temp + "/"));
    assertTrue(folder.contains("names a folder"), folder);
    assertTrue(folder.contains(temp + "/ratchet-ui.yml"), folder);
  }

  @Test
  void aMissingFileIsRefused() {
    Path file = temp.resolve("ratchet-ui.yml");
    String message = refused(() -> ConfigFileImpl.read(file));
    assertTrue(message.contains(file + " (SPRING_CONFIG_ADDITIONAL_LOCATION) is not there"));
  }

  @Test
  void readsTheTextAsWrittenAndTheVariablesItNames() throws IOException {
    Path file = temp.resolve("ratchet-ui.yml");
    Files.writeString(
        file,
        """
        server:
          port: 9443
        ratchet:
          ui:
            public-url: https://ratchet.example.com
            db:
              url: ${CORP_DB_URL}
              username: "${CORP_DB_USER}"
              password: jdbc-not-a-placeholder
            master-key: ${CORP_MK:fallback}
        """);
    Map<String, String> read = ConfigFileImpl.read(file);
    assertEquals("${CORP_DB_URL}", read.get("ratchet.ui.db.url"));
    assertEquals("9443", read.get("server.port"));

    ConfigFileImpl config = new ConfigFileImpl(file);
    assertEquals(file, config.path());
    assertEquals(Optional.of("CORP_DB_URL"), config.variable(VariableSetting.DB_URL));
    assertEquals(Optional.of("CORP_DB_USER"), config.variable(VariableSetting.DB_USERNAME));
    assertEquals(Optional.empty(), config.variable(VariableSetting.DB_PASSWORD), "a value");
    assertEquals(Optional.empty(), config.variable(VariableSetting.MASTER_KEY), "a default");
    assertEquals(Optional.empty(), config.variable(VariableSetting.TLS_CERTIFICATE), "missing");
  }

  @Test
  void onlyAWholePlaceholderNamesAVariable() {
    assertEquals(Optional.of("A_1"), ConfigFileImpl.variable(" ${A_1} "));
    assertEquals(Optional.empty(), ConfigFileImpl.variable("${1A}"));
    assertEquals(Optional.empty(), ConfigFileImpl.variable("x${A}"));
    assertEquals(Optional.empty(), ConfigFileImpl.variable("${A:b}"));
    assertEquals(Optional.empty(), ConfigFileImpl.variable((String) null));
  }

  private static String refused(Runnable call) {
    return assertThrows(ConfigFileException.class, call::run).getMessage();
  }
}
