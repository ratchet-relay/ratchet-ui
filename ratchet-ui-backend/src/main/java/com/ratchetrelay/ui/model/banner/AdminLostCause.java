package com.ratchetrelay.ui.model.banner;

import com.ratchetrelay.ui.support.ApiNames;

/** Why a user is no longer a UI admin ({@link BannerKind#ADMIN_LOST}). */
public enum AdminLostCause {
  /**
   * A rights read found no rule giving the user admin on {@code *}, and no other proof is valid.
   */
  DROPPED,
  /**
   * No rights read proved admin on {@code *} within {@code admin.proof-hours}, though the stored
   * proof still says admin.
   */
  STALE;

  /**
   * @return the sent form, such as {@code dropped}
   */
  public String id() {
    return ApiNames.of(this);
  }
}
