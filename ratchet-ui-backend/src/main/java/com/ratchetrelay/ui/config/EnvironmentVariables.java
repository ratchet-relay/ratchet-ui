package com.ratchetrelay.ui.config;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The process's environment variables, read by name: the wizard reads the variables the installer
 * names. A value never leaves the server.
 */
public interface EnvironmentVariables {

  /** A variable name the wizard takes. */
  Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,127}");

  /**
   * A variable's value.
   *
   * @param name the name (valid)
   * @return the value, empty when it is not set or blank
   */
  Optional<String> value(String name);

  /**
   * @param name a name
   * @return whether the wizard takes it
   */
  static boolean isValidName(String name) {
    return name != null && NAME.matcher(name).matches();
  }
}
