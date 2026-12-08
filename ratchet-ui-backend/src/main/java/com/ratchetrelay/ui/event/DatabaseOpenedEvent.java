package com.ratchetrelay.ui.event;

import com.ratchetrelay.ui.model.setup.DatabaseServer;
import java.io.Serial;
import org.springframework.context.ApplicationEvent;

/**
 * Published (a Spring application event, in the thread that opened it) once the database is open
 * and migrated, at start or later: the work that reads it at start runs then (the install row and
 * the master key check, the registration check, recovery). A listener that throws closes it again,
 * and the open fails with that message. An {@link ApplicationEvent}, so its listeners are beans
 * that implement {@code ApplicationListener}: known before the start opens the database (an
 * {@code @EventListener} method is registered only after it).
 */
public final class DatabaseOpenedEvent extends ApplicationEvent {

  @Serial private static final long serialVersionUID = 1L;

  private final transient DatabaseServer server;

  /**
   * @param server what was opened
   */
  public DatabaseOpenedEvent(DatabaseServer server) {
    super(server);
    this.server = server;
  }

  /**
   * @return what was opened
   */
  public DatabaseServer server() {
    return server;
  }

  @Override
  public String toString() {
    return "DatabaseOpenedEvent{" + server + "}";
  }
}
