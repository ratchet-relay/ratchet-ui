package com.ratchetrelay.ui.model.setup;

import java.util.Optional;

/**
 * The master key step: the variable, the key's id and file once loaded, and whether it is bound to
 * this install. Never the key.
 */
public final class MasterKeyStep {

  private final VariableState variable;
  private final String keyId;
  private final String file;
  private final boolean bound;

  /**
   * @param variable the variable
   * @param keyId the loaded key's id (the first bytes of its SHA-256, hex), or null
   * @param file the file holding it ({@code file:}), or null
   * @param bound whether the step is done
   */
  public MasterKeyStep(VariableState variable, String keyId, String file, boolean bound) {
    this.variable = variable;
    this.keyId = keyId;
    this.file = file;
    this.bound = bound;
  }

  /**
   * @return the variable
   */
  public VariableState variable() {
    return variable;
  }

  /**
   * @return the loaded key's id, empty before one is loaded
   */
  public Optional<String> keyId() {
    return Optional.ofNullable(keyId);
  }

  /**
   * @return the file holding the key, empty when the variable holds it
   */
  public Optional<String> file() {
    return Optional.ofNullable(file);
  }

  /**
   * @return whether the key is bound to this install
   */
  public boolean isBound() {
    return bound;
  }

  @Override
  public String toString() {
    return "MasterKeyStep{" + variable + ", keyId=" + keyId + ", file=" + file + ", " + bound + "}";
  }
}
