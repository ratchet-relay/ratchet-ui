package com.ratchetrelay.ui.exception;

import java.io.Serial;

/**
 * A TLS certificate or key that cannot be served. The message names the variable, never a value.
 */
public final class TlsException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  /** Why. */
  public enum Reason {
    /** No certificate, or not one that can be read. */
    CERTIFICATE_INVALID,
    /** No private key, or not one that can be read (encrypted, or an unknown type). */
    INVALID_KEY,
    /** The key does not belong to the certificate. */
    KEY_MISMATCH,
    /** The certificate expired. */
    CERTIFICATE_EXPIRED,
    /** The certificate is not valid yet. */
    NOT_YET_VALID
  }

  private final Reason reason;

  /**
   * @param reason why
   * @param message what to tell the installer; never a value
   */
  public TlsException(Reason reason, String message) {
    super(message);
    this.reason = reason;
  }

  /**
   * @return why
   */
  public Reason reason() {
    return reason;
  }
}
