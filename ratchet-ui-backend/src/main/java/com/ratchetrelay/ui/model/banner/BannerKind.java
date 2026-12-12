package com.ratchetrelay.ui.model.banner;

import com.ratchetrelay.ui.support.ApiNames;

/** What a banner tells. */
public enum BannerKind {
  /** A cluster's intermediate CA ends within {@code issuer.banner-days}. */
  ISSUER_EXPIRING,
  /** A cluster's intermediate CA has ended: its users cannot connect until a rekey. */
  ISSUER_EXPIRED,
  /** A recovery ran: to every UI admin but its recovery account, until each dismisses it. */
  RECOVERY_RUN,
  /**
   * The reader is no longer a UI admin though a certificate of theirs proved admin on {@code *}: a
   * rights read found the rule gone, or no read renewed the proof in time ({@link AdminLostCause}).
   */
  ADMIN_LOST;

  /**
   * @return the sent form, such as {@code issuerExpiring}
   */
  public String id() {
    return ApiNames.of(this);
  }
}
