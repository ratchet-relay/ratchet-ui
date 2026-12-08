package com.ratchetrelay.ui.model.setup;

/** Where a {@link VariableSetting}'s value comes from. */
public enum VariableSource {

  /** The variable the config file names (the wizard wrote it). */
  FILE,
  /** The default variable ({@code RATCHET_UI_DB_URL}): the step is preset. */
  DEFAULT,
  /** A property given another way (a flag, a system property): the step is preset. */
  PROPERTY,
  /** Nothing yet. */
  NONE
}
