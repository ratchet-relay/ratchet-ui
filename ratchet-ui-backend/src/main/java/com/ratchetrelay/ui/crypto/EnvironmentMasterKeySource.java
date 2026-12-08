package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.exception.CryptoException;
import com.ratchetrelay.ui.support.SecretReference;
import java.util.Optional;

/**
 * The {@link MasterKeySource} over the properties: base64 of 32 bytes, or {@code file:} and an
 * absolute path to a file holding that (see {@link SecretReference} for the checks of the file).
 * Base64 never holds {@code :}, so the two cannot be confused.
 */
public final class EnvironmentMasterKeySource implements MasterKeySource {

  /** The property, as messages name it when no variable does. */
  public static final String PROPERTY = "ratchet.ui.master-key";

  private final RatchetUiConfiguration ui;

  /**
   * @param ui the properties
   */
  public EnvironmentMasterKeySource(RatchetUiConfiguration ui) {
    this.ui = ui;
  }

  @Override
  public Optional<String> given() {
    String value = ui.masterKey();
    return value == null || value.isBlank() ? Optional.empty() : Optional.of(value.strip());
  }

  @Override
  public String describe(String variable, String given) {
    String name = name(variable);

    if (SecretReference.isFile(given)) {
      try {
        return "the file " + SecretReference.path(name, given.strip());
      } catch (IllegalStateException e) {
        return "a file reference in " + name + " that is not valid";
      }
    }

    return variable == null ? "the property " + PROPERTY : "the variable " + variable;
  }

  @Override
  public MasterKey load(String variable, String given) {
    String name = name(variable);
    String text;

    try {
      text = SecretReference.resolve(name, given.strip());
    } catch (IllegalStateException e) {
      throw new CryptoException(e.getMessage(), e);
    }

    try {
      return MasterKey.fromBase64(text);
    } catch (CryptoException e) {
      throw new CryptoException(
          name + (SecretReference.isFile(given) ? " (its file)" : "") + ": " + e.getMessage());
    }
  }

  private static String name(String variable) {
    return variable == null ? PROPERTY : variable;
  }
}
