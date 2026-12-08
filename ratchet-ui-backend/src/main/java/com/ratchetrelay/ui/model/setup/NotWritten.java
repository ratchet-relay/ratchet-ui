package com.ratchetrelay.ui.model.setup;

/** Why the config file could not be written: the wizard then shows it to deploy. */
public enum NotWritten {

  /** The folder cannot be written (a read-only pod). */
  READ_ONLY,
  /** The folder does not exist. */
  NO_FOLDER
}
