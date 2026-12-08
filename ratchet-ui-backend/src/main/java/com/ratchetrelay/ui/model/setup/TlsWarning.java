package com.ratchetrelay.ui.model.setup;

/** What the TLS step warns about a certificate it serves anyway. */
public enum TlsWarning {

  /** Signed by its own key: browsers trust it only when told to. */
  SELF_SIGNED,
  /**
   * Its chain does not reach a public CA (the JVM's trust store): browsers trust it only where its
   * issuer is trusted, such as a company CA pushed to its machines. Passkeys need that trust.
   */
  PRIVATE_ISSUER,
  /** It expires within 30 days. */
  EXPIRES_SOON
}
