package com.ratchetrelay.ui.model.banner;

import java.util.Locale;

/** What a banner tells. */
public enum BannerKind {
  /** A cluster's intermediate CA ends within {@code issuer.banner-days}. */
  ISSUER_EXPIRING,
  /** A cluster's intermediate CA has ended: its users cannot connect until a rekey. */
  ISSUER_EXPIRED,
  /** A recovery ran: to every UI admin but its recovery account, until each dismisses it. */
  RECOVERY_RUN;

  /**
   * @return the sent form, such as {@code issuer-expiring}
   */
  public String id() {
    return name().toLowerCase(Locale.ROOT).replace('_', '-');
  }
}
