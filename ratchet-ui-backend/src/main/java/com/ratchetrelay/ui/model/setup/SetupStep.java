package com.ratchetrelay.ui.model.setup;

import com.ratchetrelay.ui.support.ApiNames;

/**
 * The wizard's steps. The order of the constants is the order with e-mail verification required;
 * without it, {@link #SMTP} comes after {@link #RECOVERY} ({@link SetupStatus} holds the order for
 * this install). Ids, not numbers, name the steps.
 */
public enum SetupStep {

  /**
   * The setup token from the log opens a setup session. Over plain HTTP before the TLS step, then
   * again over HTTPS: the switch ends every setup session and prints a new token.
   */
  TOKEN,
  /**
   * TLS: this app serves HTTPS from the certificate and key the variables named here hold (or
   * preset), switched on in the running app; or HTTPS ends before it (a proxy), or nowhere, and it
   * stays on HTTP.
   */
  TLS,
  /**
   * The PostgreSQL database: the variables holding it, named here (or preset); done once it is
   * open.
   */
  DATABASE,
  /**
   * The master key: the variable holding it, named here (or preset); bound once a kept copy is
   * confirmed.
   */
  MASTER_KEY,
  /** The public URL of the UI. */
  PUBLIC_URL,
  /**
   * The login methods, the allowed e-mail domains, and whether local accounts need a confirmed
   * address.
   */
  AUTHENTICATION,
  /** Mail (SMTP), on after a check code came back, or off. */
  SMTP,
  /** The first account: signed in through a method, or a local account (confirmed if required). */
  FIRST_ACCOUNT,
  /** Open registration or approval. */
  REGISTRATION,
  /** Whether recovery offers to clear the admins. */
  RECOVERY,
  /** The first account's passkey or passphrase. */
  UNLOCK,
  /** The first cluster, with a proven admin certificate. */
  CLUSTER;

  /**
   * @return the id in the REST API, such as {@code publicUrl}
   */
  public String id() {
    return ApiNames.of(this);
  }

  /**
   * The step of an id.
   *
   * @param id such as {@code firstAccount}
   * @return the step
   * @throws IllegalArgumentException when unknown
   */
  public static SetupStep fromId(String id) {
    for (SetupStep s : values()) {
      if (s.id().equals(id)) {
        return s;
      }
    }

    throw new IllegalArgumentException("unknown setup step: " + id);
  }

  /**
   * Whether this step comes at or before another in the order of the constants.
   *
   * @param other the other step
   * @return true when this step is not later
   */
  public boolean atOrBefore(SetupStep other) {
    return ordinal() <= other.ordinal();
  }
}
