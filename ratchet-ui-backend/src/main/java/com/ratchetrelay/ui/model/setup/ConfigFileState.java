package com.ratchetrelay.ui.model.setup;

import java.util.Optional;

/** The config file as the wizard shows it: where, whether written (why not), and its text. */
public final class ConfigFileState {

  private final String path;
  private final NotWritten notWritten;
  private final String text;

  /**
   * @param path where it is read and written
   * @param notWritten why the names are not on disk, or null when they are
   * @param text its text
   */
  public ConfigFileState(String path, NotWritten notWritten, String text) {
    this.path = path;
    this.notWritten = notWritten;
    this.text = text;
  }

  /**
   * @return where it is read and written
   */
  public String path() {
    return path;
  }

  /**
   * @return why the names are not on disk, empty when they are
   */
  public Optional<NotWritten> notWritten() {
    return Optional.ofNullable(notWritten);
  }

  /**
   * @return its text (names only)
   */
  public String text() {
    return text;
  }

  @Override
  public String toString() {
    return "ConfigFileState{" + path + ", notWritten=" + notWritten + "}";
  }
}
