package com.ratchetrelay.ui.model.recovery;

/** The answer to a recovery token. */
public enum RecoveryTokenCheck {
  /** The token matches: a recovery session may open. */
  ACCEPTED,
  /** The token does not match. */
  REFUSED,
  /** Too many wrong tokens from this client; try later. */
  LIMITED,
  /** Recovery is not running: no token is valid. */
  NOT_RUNNING
}
