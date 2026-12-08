package com.ratchetrelay.ui.crypto;

import java.util.Optional;

/**
 * Where the master key comes from: the property {@code ratchet.ui.master-key} (from the variable
 * the config file names, {@code RATCHET_UI_MASTER_KEY}, or a flag), or a variable the wizard names.
 * Each holds the key (base64 of 32 bytes) or {@code file:} and an absolute path to a file holding
 * it.
 */
public interface MasterKeySource {

  /**
   * The key given at start, as given.
   *
   * @return the value, empty when none is given
   */
  Optional<String> given();

  /**
   * Where a given key is, for the wizard and the log: {@code the variable MK_7731} or {@code the
   * file /run/secrets/key}. Never the key.
   *
   * @param variable the variable holding it, or null for the property
   * @param given the value given
   * @return the description
   */
  String describe(String variable, String given);

  /**
   * Loads a given key (a file is checked and read).
   *
   * @param variable the variable holding it, or null for the property (messages name it)
   * @param given the value given
   * @return the key
   * @throws CryptoException when it is invalid, or its file not usable
   */
  MasterKey load(String variable, String given);
}
