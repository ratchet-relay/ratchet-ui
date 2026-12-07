package com.ratchetrelay.ui.security;

import java.io.Serial;
import java.io.Serializable;
import java.security.Principal;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * The principal of a recovery session: the run the recovery token opened it in. A session of a run
 * that is no longer running is ended ({@link RecoveryModeFilter}).
 */
public final class RecoverySession implements Principal, Serializable {

  @Serial private static final long serialVersionUID = 1L;

  private final long runId;

  /**
   * @param runId the recovery run
   */
  public RecoverySession(long runId) {
    this.runId = runId;
  }

  /**
   * The recovery session of an authentication.
   *
   * @param authentication the authentication, or null
   * @return the recovery session, empty for none
   */
  public static Optional<RecoverySession> of(Authentication authentication) {
    return authentication != null && authentication.getPrincipal() instanceof RecoverySession r
        ? Optional.of(r)
        : Optional.empty();
  }

  /**
   * @return the recovery session of the current request, if any
   */
  public static Optional<RecoverySession> current() {
    return of(SecurityContextHolder.getContext().getAuthentication());
  }

  /**
   * @return the recovery run
   */
  public long runId() {
    return runId;
  }

  @Override
  public String getName() {
    return "recovery";
  }

  @Override
  public String toString() {
    return "RecoverySession{runId=" + runId + "}";
  }
}
