package com.ratchetrelay.ui.model.auth;

/** Under which rules a sign-in or a registration runs. */
public enum SignInMode {
  /** Setup is finished: the registration mode and the allowed domains decide. */
  NORMAL,
  /**
   * Before setup is finished: the wizard's first account, from a setup session, is made active
   * whatever the registration mode; once it is claimed, no other user is made and only it signs in
   * until setup finishes, also while the cluster step waits (the allowed domains still apply).
   */
  FIRST_ACCOUNT,
  /**
   * While recovery runs, from a recovery session: the identity becomes the run's recovery account.
   * A new one is made active whatever the registration mode (the allowed domains still apply); a
   * pending or disabled user is made active; another user than the one the run already claimed is
   * refused.
   */
  RECOVERY
}
