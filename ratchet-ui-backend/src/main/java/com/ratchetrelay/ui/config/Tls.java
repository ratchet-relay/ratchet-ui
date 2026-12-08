package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.support.TlsMaterial;
import java.util.Optional;

/**
 * How this app serves its port: HTTPS from the certificate and key the config file names, loaded at
 * start (a certificate that cannot be served stops the start), or plain HTTP with {@code
 * ratchet.ui.plain-http} (the local image and tests). The management port is always plain HTTP.
 */
public interface Tls {

  /**
   * @return whether the app's port serves HTTPS
   */
  boolean https();

  /**
   * @return the certificate and key served, empty on plain HTTP
   */
  Optional<TlsMaterial> material();

  /**
   * @return the app's port, once the web server started (-1 before)
   */
  int port();
}
