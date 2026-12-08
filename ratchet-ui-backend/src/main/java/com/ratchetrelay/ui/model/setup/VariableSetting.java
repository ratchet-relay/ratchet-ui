package com.ratchetrelay.ui.model.setup;

/**
 * A setting the wizard takes by the name of the environment variable holding it, never by value:
 * the config file maps its property to that variable ({@code ratchet.ui.db.password:
 * "${ASBASDFASD:}"}). Without the file, the default variable binds by Spring's relaxed names.
 */
public enum VariableSetting {

  /** The TLS certificate: PEM (the server's, then its chain), or {@code file:/path}. */
  TLS_CERTIFICATE("ratchet.ui.tls.certificate", "RATCHET_UI_TLS_CERTIFICATE"),
  /** The TLS certificate's private key: PEM, unencrypted, or {@code file:/path}. */
  TLS_KEY("ratchet.ui.tls.key", "RATCHET_UI_TLS_KEY"),
  /** The database's JDBC URL. */
  DB_URL("ratchet.ui.db.url", "RATCHET_UI_DB_URL"),
  /** The database user. */
  DB_USERNAME("ratchet.ui.db.username", "RATCHET_UI_DB_USERNAME"),
  /** The database password (or {@code file:/path}). */
  DB_PASSWORD("ratchet.ui.db.password", "RATCHET_UI_DB_PASSWORD"),
  /** The master key (or {@code file:/path}). */
  MASTER_KEY("ratchet.ui.master-key", "RATCHET_UI_MASTER_KEY");

  private final String property;
  private final String defaultVariable;

  VariableSetting(String property, String defaultVariable) {
    this.property = property;
    this.defaultVariable = defaultVariable;
  }

  /**
   * @return the property, such as {@code ratchet.ui.db.url}
   */
  public String property() {
    return property;
  }

  /**
   * @return the variable that binds without the file, such as {@code RATCHET_UI_DB_URL}
   */
  public String defaultVariable() {
    return defaultVariable;
  }

  /**
   * The setting of a property.
   *
   * @param property the property
   * @return the setting, or null for another property
   */
  public static VariableSetting ofProperty(String property) {
    for (VariableSetting s : values()) {
      if (s.property.equals(property)) {
        return s;
      }
    }

    return null;
  }
}
