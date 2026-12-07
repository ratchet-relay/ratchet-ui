package com.ratchetrelay.ui.model.banner;

import com.ratchetrelay.ui.support.ApiNames;

/** What a banner tells. */
public enum BannerKind {
  /** A cluster's intermediate CA ends within {@code issuer.banner-days}. */
  ISSUER_EXPIRING,
  /** A cluster's intermediate CA has ended: its users cannot connect until a rekey. */
  ISSUER_EXPIRED,
  /** A recovery ran: to every UI admin but its recovery account, until each dismisses it. */
  RECOVERY_RUN;

  /**
   * @return the sent form, such as {@code issuerExpiring}
   */
  public String id() {
    return ApiNames.of(this);
  }
}
