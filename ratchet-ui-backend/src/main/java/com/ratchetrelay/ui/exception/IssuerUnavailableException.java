package com.ratchetrelay.ui.exception;

import java.io.Serial;

/**
 * An issuer key kept outside the database cannot be used now: its PKCS#11 token is not configured,
 * cannot be reached or logged in to, holds no key by the issuer's label, holds another key under
 * it, or gave a signature that does not check. Answered 503 {@code issuer-unavailable}, retryable:
 * clusters whose keys are elsewhere keep working.
 */
public final class IssuerUnavailableException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  /**
   * @param message what failed; never a PIN or a key
   */
  public IssuerUnavailableException(String message) {
    super(message);
  }

  /**
   * @param message what failed; never a PIN or a key
   * @param cause the cause
   */
  public IssuerUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
