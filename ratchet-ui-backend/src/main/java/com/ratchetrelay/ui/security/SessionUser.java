package com.ratchetrelay.ui.security;

import java.io.Serial;
import java.io.Serializable;
import java.security.Principal;
import java.util.Objects;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * The principal of a signed-in session: the user's id, the session version it signed in under (a
 * raised version ends the session), and the recovery run it signed in from, if it signed in from a
 * recovery session (then it is that run's recovery account while the run lasts). Everything else is
 * read from the database.
 */
public final class SessionUser implements Principal, Serializable {

  @Serial private static final long serialVersionUID = 3L;

  private final long id;
  private final int version;
  private final Long recoveryRunId;

  /**
   * @param id the user's id
   * @param version the user's session version at sign-in
   */
  public SessionUser(long id, int version) {
    this(id, version, null);
  }

  /**
   * @param id the user's id
   * @param version the user's session version at sign-in
   * @param recoveryRunId the recovery run the session signed in from, or null
   */
  public SessionUser(long id, int version, Long recoveryRunId) {
    this.id = id;
    this.version = version;
    this.recoveryRunId = recoveryRunId;
  }

  /**
   * The signed-in user of an authentication.
   *
   * @param authentication the authentication, or null
   * @return the user, empty for none (no session, or a setup session only)
   */
  public static Optional<SessionUser> of(Authentication authentication) {
    return authentication != null && authentication.getPrincipal() instanceof SessionUser u
        ? Optional.of(u)
        : Optional.empty();
  }

  /**
   * @return the signed-in user of the current request, if any
   */
  public static Optional<SessionUser> current() {
    return of(SecurityContextHolder.getContext().getAuthentication());
  }

  /**
   * @return the user's id
   */
  public long id() {
    return id;
  }

  /**
   * @return the session version it signed in under
   */
  public int version() {
    return version;
  }

  /**
   * @return the recovery run the session signed in from, empty for a normal sign-in
   */
  public Optional<Long> recoveryRunId() {
    return Optional.ofNullable(recoveryRunId);
  }

  @Override
  public String getName() {
    return "user-" + id;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof SessionUser other
        && other.id == id
        && other.version == version
        && Objects.equals(other.recoveryRunId, recoveryRunId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, version, recoveryRunId);
  }

  @Override
  public String toString() {
    return getName();
  }
}
