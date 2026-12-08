package com.ratchetrelay.ui.model.setup;

/** What the public URL step warns about a URL it takes anyway. */
public enum PublicUrlWarning {

  /**
   * The URL's host is not among the names of the certificate this app serves: browsers coming
   * straight here refuse it (a proxy in front may present another certificate).
   */
  NOT_IN_CERTIFICATE
}
