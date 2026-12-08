package com.ratchetrelay.ui.exception;

import java.io.Serial;

/**
 * Stops the start: the operator's config file is missing or wrong, a variable it names holds
 * nothing, or the TLS certificate cannot be served. The message says what to fix (never a value);
 * {@code config.ConfigFileFailureAnalyzer} prints it.
 */
public final class ConfigFileException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  /**
   * @param message what is wrong and what to fix
   */
  public ConfigFileException(String message) {
    super(message);
  }

  /**
   * @param message what is wrong and what to fix
   * @param cause the cause
   */
  public ConfigFileException(String message, Throwable cause) {
    super(message, cause);
  }
}
