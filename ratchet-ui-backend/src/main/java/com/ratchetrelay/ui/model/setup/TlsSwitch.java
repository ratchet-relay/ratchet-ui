package com.ratchetrelay.ui.model.setup;

/** Where a switch of the running app to HTTPS stands. */
public enum TlsSwitch {
  /** None asked, or done. */
  NONE,
  /** Asked: the app answers, then switches within seconds. */
  SWITCHING,
  /** It failed: still on plain HTTP; a restart serves HTTPS from the config file. */
  FAILED
}
