package com.ratchetrelay.ui.model.setup;

import com.ratchetrelay.ui.support.ApiNames;

/**
 * The wizard's steps, in order ({@link SetupStatus#order()}). Ids, not numbers, name the steps. The
 * first cluster is not one: it is added after setup mode ends, through the cluster routes.
 */
public enum SetupStep {

  /** The setup token from the log opens a setup session. */
  TOKEN,
  /**
   * The master key the config file names, shown with the rest of the environment; bound once a kept
   * copy is confirmed.
   */
  MASTER_KEY,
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
  /** The first account's passkey or passphrase; setup mode ends after it. */
  UNLOCK;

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
