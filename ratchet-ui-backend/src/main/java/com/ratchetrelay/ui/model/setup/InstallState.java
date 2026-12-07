package com.ratchetrelay.ui.model.setup;

/** Where the install stands: {@link #SETUP}, then {@link #CLUSTER}, then {@link #DONE}. */
public enum InstallState {
  /** Setup mode: the setup token and the wizard's steps up to the unlock step. */
  SETUP,
  /**
   * Setup mode ended (the setup token is void); the cluster step waits: only the first account
   * signs in, and it reaches only what adding the first cluster needs.
   */
  CLUSTER,
  /** Setup finished; the app serves everything. */
  DONE
}
