package com.ratchetrelay.ui.model.setup;

import java.util.Optional;

/** The master key step: the key's id, and whether it is bound to this install. Never the key. */
public final class MasterKeyStep {

  private final String keyId;
  private final boolean bound;

  /**
   * @param keyId the key's id (the first bytes of its SHA-256, hex), or null when not usable
   * @param bound whether the step is done
   */
  public MasterKeyStep(String keyId, boolean bound) {
    this.keyId = keyId;
    this.bound = bound;
  }

  /**
   * @return the key's id, empty when the key given cannot be used
   */
  public Optional<String> keyId() {
    return Optional.ofNullable(keyId);
  }

  /**
   * @return whether the key is bound to this install
   */
  public boolean isBound() {
    return bound;
  }

  @Override
  public String toString() {
    return "MasterKeyStep{keyId=" + keyId + ", bound=" + bound + "}";
  }
}
