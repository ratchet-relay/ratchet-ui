package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.model.setup.VariableSetting;
import java.nio.file.Path;
import java.util.Optional;

/**
 * The operator's config file ({@code ratchet-ui.yml} in the template), named by {@code
 * SPRING_CONFIG_ADDITIONAL_LOCATION}: the public URL, the port, and for each {@link
 * VariableSetting} a placeholder naming the environment variable holding it. The app never writes
 * it; {@link ConfigFileLoader} checks it at start.
 */
public interface ConfigFile {

  /** The template's name. */
  String NAME = "ratchet-ui.yml";

  /**
   * @return where it is
   */
  Path path();

  /**
   * The variable a setting comes from.
   *
   * @param setting the setting
   * @return the variable's name, empty when the file does not name one (a TLS setting on plain
   *     HTTP)
   */
  Optional<String> variable(VariableSetting setting);
}
