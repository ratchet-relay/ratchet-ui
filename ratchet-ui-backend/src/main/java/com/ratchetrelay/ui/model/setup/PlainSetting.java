package com.ratchetrelay.ui.model.setup;

/**
 * A setting the config file holds as a plain value, not a variable's name: never a secret. Written
 * by the TLS step.
 */
public enum PlainSetting {

  /** Whether this app serves HTTPS itself: {@code false} when HTTPS ends before it, or nowhere. */
  TLS_ENABLED("ratchet.ui.tls.enabled"),
  /** The port the app serves on (Spring's own property). */
  SERVER_PORT("server.port");

  private final String property;

  PlainSetting(String property) {
    this.property = property;
  }

  /**
   * @return the property, such as {@code server.port}
   */
  public String property() {
    return property;
  }
}
