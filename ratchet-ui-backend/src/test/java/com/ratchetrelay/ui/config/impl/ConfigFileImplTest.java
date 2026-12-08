package com.ratchetrelay.ui.config.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.model.setup.NotWritten;
import com.ratchetrelay.ui.model.setup.PlainSetting;
import com.ratchetrelay.ui.model.setup.VariableSetting;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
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

  /** Plain values beside the names: unquoted, read back, and the port at the top level. */
  @Test
  void plainValuesAreWrittenBesideTheNames() throws IOException {
    Path path = temp.resolve("ratchet-ui.yml");
    ConfigFileImpl file = new ConfigFileImpl(path);
    assertTrue(file.deployed(), "nothing taken, nothing on disk");
    assertEquals(
        Optional.empty(),
        file.update(
            Map.of(
                VariableSetting.TLS_CERTIFICATE, "CORP_CERT", VariableSetting.TLS_KEY, "CORP_KEY"),
            Map.of(PlainSetting.TLS_ENABLED, "true", PlainSetting.SERVER_PORT, "8443")));
    String text = Files.readString(path);
    assertTrue(
        text.endsWith(
            """
            ratchet:
              ui:
                tls:
                  certificate: "${CORP_CERT:}"
                  key: "${CORP_KEY:}"
                  enabled: true
            server:
              port: 8443
            """),
        text);
    assertTrue(file.deployed());
    ConfigFileImpl again = new ConfigFileImpl(path);
    assertEquals(Optional.of("8443"), again.value(PlainSetting.SERVER_PORT));
    assertEquals(Optional.of("true"), again.value(PlainSetting.TLS_ENABLED));
    assertEquals(Optional.of("CORP_KEY"), again.variable(VariableSetting.TLS_KEY));
    assertEquals(text, again.text());
  }

  /** Deployed: the file on disk holds what the wizard took, read again each time. */
  @Test
  void deployedReadsTheFileAgain() throws IOException {
    Path path = temp.resolve("nowhere/ratchet-ui.yml");
    ConfigFileImpl file = new ConfigFileImpl(path);
    file.name(Map.of(VariableSetting.DB_URL, "ASDF"));
    assertFalse(file.deployed(), "not written: no folder");
    Files.createDirectories(path.getParent());
    Files.writeString(path, "ratchet:\n  ui:\n    db:\n      url: \"${OTHER:}\"\n");
    assertFalse(file.deployed(), "another name");
    Files.writeString(path, file.text());
    assertTrue(file.deployed(), "deployed by hand");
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

  /**
   * A write that fails is said and the names kept. A directory where the file goes fails the move
   * even for root, which a read-only folder does not stop (the CI container runs as root).
   */
  @Test
  void aFailedWriteIsSaidAndTheNamesKept() throws IOException {
    Path path = temp.resolve("ratchet-ui.yml");
    Files.createDirectories(path.resolve("taken"));
    ConfigFileImpl file = new ConfigFileImpl(path);
    assertEquals(
        Optional.of(NotWritten.READ_ONLY), file.name(Map.of(VariableSetting.DB_URL, "ASDF")));
    assertEquals(Optional.of(NotWritten.READ_ONLY), file.notWritten());
    assertEquals(Optional.of("ASDF"), file.variable(VariableSetting.DB_URL));
    assertTrue(file.text().contains("url: \"${ASDF:}\""));
    assertTrue(Files.isDirectory(path));

    try (Stream<Path> left = Files.list(temp)) {
      assertEquals(List.of(path), left.toList(), "no temporary file left behind");
    }
  }
}
