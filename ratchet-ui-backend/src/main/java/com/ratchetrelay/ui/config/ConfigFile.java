package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.model.setup.NotWritten;
import com.ratchetrelay.ui.model.setup.PlainSetting;
import com.ratchetrelay.ui.model.setup.VariableSetting;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

/**
 * The config file the wizard writes, {@code ratchet-ui.yml}: for each {@link VariableSetting} the
 * name of the environment variable holding it, as a Spring placeholder with an empty default
 * ({@code ratchet.ui.db.password: "${ASBASDFASD:}"}); never a secret value. Beside them, the {@link
 * PlainSetting}s the TLS step writes ({@code server.port: 8443}). Read at start (before anything
 * binds) from the first folder in {@code spring.config.additional-location}, else from the jar's
 * folder. Written whole where that folder is writable; otherwise kept in memory, and the wizard
 * shows it to deploy (a Kubernetes ConfigMap).
 */
public interface ConfigFile {

  /** The file's name. */
  String NAME = "ratchet-ui.yml";

  /**
   * @return where the file is read and written
   */
  Path path();

  /**
   * The variable named for a setting, written or not yet.
   *
   * @param setting the setting
   * @return the variable's name, empty when the file names none
   */
  Optional<String> variable(VariableSetting setting);

  /**
   * The plain value of a setting, written or not yet.
   *
   * @param setting the setting
   * @return the value as written, empty when the file holds none
   */
  Optional<String> value(PlainSetting setting);

  /**
   * Names variables, then writes the file when it can.
   *
   * @param variables the settings and their variables (valid names)
   * @return empty when written, else why not
   */
  default Optional<NotWritten> name(Map<VariableSetting, String> variables) {
    return update(variables, Map.of());
  }

  /**
   * Names variables and sets plain values, then writes the file when it can.
   *
   * @param variables the settings and their variables (valid names)
   * @param values the plain settings and their values
   * @return empty when written, else why not
   */
  Optional<NotWritten> update(
      Map<VariableSetting, String> variables, Map<PlainSetting, String> values);

  /**
   * Whether the file on disk holds what this file holds in memory: read again each time, since a
   * mounted Kubernetes ConfigMap changes in place. True when nothing was named.
   *
   * @return true when deployed
   */
  boolean deployed();

  /**
   * @return why the names in memory are not on disk, empty when they are
   */
  Optional<NotWritten> notWritten();

  /**
   * @return the file's text, as written or as it would be
   */
  String text();
}
