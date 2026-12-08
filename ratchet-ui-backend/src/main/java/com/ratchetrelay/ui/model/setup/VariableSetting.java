package com.ratchetrelay.ui.model.setup;

/**
 * A setting the operator's config file takes from an environment variable only, never as a value:
 * its property is exactly a placeholder ({@code ratchet.ui.db.password: ${CORP_DB_PASS}}). The
 * template names the default variables.
 */
public enum VariableSetting {

  /** The TLS certificate then its chain, PEM (or {@code file:/path}). */
  TLS_CERTIFICATE("ratchet.ui.tls.certificate", "RATCHET_UI_TLS_CERTIFICATE", true),
  /** The TLS certificate's unencrypted key, PEM (or {@code file:/path}). */
  TLS_KEY("ratchet.ui.tls.key", "RATCHET_UI_TLS_KEY", true),
  /** The database's JDBC URL. */
  DB_URL("ratchet.ui.db.url", "RATCHET_UI_DB_URL", false),
  /** The database user. */
  DB_USERNAME("ratchet.ui.db.username", "RATCHET_UI_DB_USERNAME", false),
  /** The database password (or {@code file:/path}). */
  DB_PASSWORD("ratchet.ui.db.password", "RATCHET_UI_DB_PASSWORD", false),
  /** The master key (or {@code file:/path}). */
  MASTER_KEY("ratchet.ui.master-key", "RATCHET_UI_MASTER_KEY", false);

  private final String property;
  private final String defaultVariable;
  private final boolean tls;

  VariableSetting(String property, String defaultVariable, boolean tls) {
    this.property = property;
    this.defaultVariable = defaultVariable;
    this.tls = tls;
  }

  /**
   * @return the property, such as {@code ratchet.ui.db.url}
   */
  public String property() {
    return property;
  }

  /**
   * @return the variable the template names, such as {@code RATCHET_UI_DB_URL}
   */
  public String defaultVariable() {
    return defaultVariable;
  }

  /**
   * @return whether it is a TLS setting (not needed on plain HTTP)
   */
  public boolean tls() {
    return tls;
  }
}
