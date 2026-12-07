package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.service.UiAdminService;

/** The authorities a session can hold. */
public final class Authorities {

  /**
   * A setup session, opened with the setup token. Kept when that session signs in (the first
   * account).
   */
  public static final String SETUP = "SETUP";

  /** A signed-in, active user: every {@code /api} path once setup is finished. */
  public static final String USER = "USER";

  /** A signed-in user waiting for approval: only its own session. */
  public static final String PENDING = "PENDING";

  /**
   * An active user whose password an admin set: only its own session, the password change and
   * sign-out, until it sets a new password. Held instead of {@link #USER}.
   */
  public static final String PASSWORD_CHANGE = "PASSWORD_CHANGE";

  /**
   * A local user with no confirmed e-mail address while local accounts need one: only its own
   * session, re-sending the confirmation link ({@code PUT /api/session/email}) and sign-out, until
   * the address is confirmed. Held instead of {@link #USER} or {@link #PENDING}, and before {@link
   * #PASSWORD_CHANGE}.
   */
  public static final String EMAIL_CONFIRM = "EMAIL_CONFIRM";

  /**
   * An active user that {@link UiAdminService} names: {@code /api/admin/**}. Held with {@link
   * #USER}.
   */
  public static final String ADMIN = "ADMIN";

  /**
   * The first account while the cluster step waits (setup mode ended, setup not finished): it may
   * add a cluster ({@code POST /api/clusters}) as a UI admin may. It is not a UI admin: the
   * services see and change only the clusters it made. Held with {@link #USER}.
   */
  public static final String CLUSTER_STEP = "CLUSTER_STEP";

  /**
   * A recovery session, opened with the recovery token while recovery runs ({@link RecoverySession}
   * is its principal): the recovery routes and the admin routes that fix sign-in. Ends when the run
   * finishes.
   */
  public static final String RECOVERY = "RECOVERY";

  private Authorities() {}
}
