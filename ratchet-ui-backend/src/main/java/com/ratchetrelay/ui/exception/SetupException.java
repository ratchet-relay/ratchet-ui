package com.ratchetrelay.ui.exception;

import java.io.Serial;

/** A setup call that cannot be done: bad input, or a step that is not open. */
public final class SetupException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  /** Why. */
  public enum Reason {
    /** The input is not valid. */
    INVALID,
    /** A variable name the wizard does not take. */
    INVALID_NAME,
    /** A named variable holds no value. */
    NOT_SET,
    /** The variable named for the master key holds no usable key. */
    INVALID_KEY,
    /** An earlier step is not done yet. */
    OUT_OF_ORDER,
    /** The step is done already, or setup finished. */
    ALREADY_DONE,
    /** A property or environment variable sets this step. */
    PRESET,
    /** Not a port this app can serve on. */
    INVALID_PORT,
    /** The variable named for the TLS certificate holds no certificate. */
    CERTIFICATE_INVALID,
    /** The TLS key does not belong to the certificate. */
    KEY_MISMATCH,
    /** The TLS certificate expired. */
    CERTIFICATE_EXPIRED,
    /** The TLS certificate is not valid yet. */
    NOT_YET_VALID,
    /**
     * The config file holds names that are not on disk yet: deploy it (a ConfigMap) before setup
     * mode ends, or the next start forgets them.
     */
    CONFIG_FILE_NOT_DEPLOYED
  }

  private final Reason reason;

  /**
   * @param reason why
   * @param message what to tell the installer; never a secret
   */
  public SetupException(Reason reason, String message) {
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
