package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.model.setup.Blocked;
import com.ratchetrelay.ui.model.setup.TlsChoice;
import com.ratchetrelay.ui.model.setup.TlsSwitch;
import com.ratchetrelay.ui.support.TlsMaterial;
import java.util.Optional;

/**
 * How this app serves: HTTPS from the certificate and key in force at start, or plain HTTP until
 * the TLS step switches the running app to HTTPS (no restart), or for good when HTTPS ends before
 * it. The management port always serves plain HTTP (a private network).
 */
public interface Tls {

  /**
   * The choice in force: {@link TlsChoice#HTTPS} while this app serves HTTPS, {@link
   * TlsChoice#HTTP} when HTTPS ends before it ({@code ratchet.ui.tls.enabled} false, or chosen in
   * this process).
   *
   * @return the choice, empty until made
   */
  Optional<TlsChoice> choice();

  /**
   * Whether this app serves HTTPS now.
   *
   * @return true once it does
   */
  boolean serving();

  /**
   * The certificate served, or the one a switch is to serve.
   *
   * @return the material, empty on plain HTTP
   */
  Optional<TlsMaterial> material();

  /**
   * Why the TLS in force at start cannot be served: a variable named holds nothing, or what they
   * hold cannot be used. The app then serves plain HTTP, blocked.
   *
   * @return why, empty when it serves
   */
  Optional<Blocked> blocked();

  /**
   * @return where a switch stands
   */
  TlsSwitch switchState();

  /**
   * @return the port served now
   */
  int port();

  /**
   * @return the management port (never served with TLS)
   */
  int managementPort();

  /** Remembers that HTTPS ends before this app: it stays on plain HTTP. */
  void chooseHttp();

  /**
   * Switches the running app to HTTPS: after a short wait (the request that asked is answered
   * first), the plain HTTP connector stops, every session ends, {@code beforeStart} runs, and the
   * connector starts again with TLS on the port given. On failure it starts again on plain HTTP and
   * {@link #switchState()} says {@link TlsSwitch#FAILED}.
   *
   * @param material what to serve
   * @param port the port, the current one or another
   * @param beforeStart run once the sessions ended, before HTTPS answers (a new setup token)
   */
  void switchToHttps(TlsMaterial material, int port, Runnable beforeStart);
}
