package com.ratchetrelay.ui.dto.issuer;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.issuer.IssuerKeyStore;
import org.jspecify.annotations.Nullable;

/**
 * A rekey's optional body.
 *
 * @param keyStore where the new key is kept, {@code database} or {@code pkcs11}; left out: where
 *     the active key is
 */
public record IssuerRekeyRequest(@Nullable String keyStore) {

  /**
   * @return where the new key is kept; null when left out
   * @throws RefusedException INVALID
   */
  public IssuerKeyStore issuerKeyStore() {
    try {
      return keyStore == null ? null : IssuerKeyStore.fromId(keyStore);
    } catch (IllegalArgumentException e) {
      throw new RefusedException(RefusedException.Reason.INVALID, "keyStore: database or pkcs11");
    }
  }
}
