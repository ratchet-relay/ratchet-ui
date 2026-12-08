package com.ratchetrelay.ui.model.setup;

/** What the wizard warns about the certificate this app serves anyway. */
public enum TlsWarning {

  /** Signed by its own key: browsers trust it only when told to. */
  SELF_SIGNED,
  /**
   * Its chain does not reach a public CA (the JVM's trust store): browsers trust it only where its
   * issuer is trusted, such as a company CA pushed to its machines. Passkeys need that trust.
   */
  PRIVATE_ISSUER,
  /** It expires within 30 days. */
  EXPIRES_SOON,
  /**
   * The public URL's host is not among its names: browsers coming straight here refuse it (fine
   * when a proxy in front presents another certificate).
   */
  NOT_IN_CERTIFICATE
}
