package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.ui.config.EnvironmentVariables;
import java.util.Optional;

/** The {@link EnvironmentVariables} of this process ({@link System#getenv(String)}). */
public final class EnvironmentVariablesImpl implements EnvironmentVariables {

  @Override
  public Optional<String> value(String name) {
    String value = System.getenv(name);
    return value == null || value.isBlank() ? Optional.empty() : Optional.of(value);
  }
}
