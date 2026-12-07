package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.repository.AuditRepository;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.security.Sessions;
import com.ratchetrelay.ui.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** The {@link AuditService} over the {@link AuditRepository}. */
public final class AuditServiceImpl implements AuditService {

  private final AuditRepository events;
  private final Clock clock;

  /**
   * @param events the audit table
   * @param clock the clock
   */
  public AuditServiceImpl(AuditRepository events, Clock clock) {
    this.events = events;
    this.clock = clock;
  }

  @Override
  public void record(AuditEvent event) {
    AuditEvent completed = event.completed(null, clock.instant(), currentClient(), currentUser());
    Optional<Long> recovery =
        Sessions.recoveryRun(SecurityContextHolder.getContext().getAuthentication());

    // A recovery session has no user, and the recovery account acts in the run: its rows name it.
    if (recovery.isPresent()) {
      completed = completed.withDetail(RECOVERY_RUN, Long.toString(recovery.get()));
    }

    events.insert(completed);
  }

  @Override
  public List<AuditEvent> find(AuditQuery query) {
    return events.find(query);
  }

  @Override
  public int deleteBefore(Instant cut) {
    return events.deleteBefore(cut);
  }

  /** The signed-in user of the current request, for events that name none. */
  private static Long currentUser() {
    return SessionUser.current().map(SessionUser::id).orElse(null);
  }

  private static String currentClient() {
    RequestAttributes attributes = RequestContextHolder.getRequestAttributes();

    if (attributes instanceof ServletRequestAttributes servlet) {
      HttpServletRequest request = servlet.getRequest();
      return request.getRemoteAddr();
    }

    return null;
  }
}
