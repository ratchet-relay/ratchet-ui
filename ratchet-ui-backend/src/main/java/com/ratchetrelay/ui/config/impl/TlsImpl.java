package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.ui.config.ConfigFile;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.config.Tls;
import com.ratchetrelay.ui.exception.ConfigFileException;
import com.ratchetrelay.ui.exception.TlsException;
import com.ratchetrelay.ui.model.setup.TlsCertificate;
import com.ratchetrelay.ui.model.setup.TlsWarning;
import com.ratchetrelay.ui.model.setup.VariableSetting;
import com.ratchetrelay.ui.support.TlsMaterial;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.apache.catalina.connector.Connector;
import org.apache.commons.logging.LogFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.tomcat.SslConnectorCustomizer;
import org.springframework.boot.web.server.Ssl;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;

/**
 * The {@link Tls}: loads the certificate and key when made, before the web server starts. A
 * certificate that cannot be served (unreadable, no key, the key not its own) stops the start; a
 * self-signed, expired or not yet valid one is served, with a warning in the log.
 */
public final class TlsImpl implements Tls, ApplicationListener<WebServerInitializedEvent> {

  private static final Logger LOG = LoggerFactory.getLogger(TlsImpl.class);

  private final TlsMaterial material;
  private volatile int port = -1;

  /**
   * @param ui the properties
   * @param configFile the config file (the variables' names, for messages)
   * @param clock the clock
   * @throws ConfigFileException when HTTPS is due and the certificate cannot be served
   */
  public TlsImpl(RatchetUiConfiguration ui, ConfigFile configFile, Clock clock) {
    if (ui.plainHttp()) {
      LOG.warn(
          "Plain HTTP (ratchet.ui.plain-http): meant for the local image and tests; anywhere"
              + " else only behind a proxy that ends HTTPS (passkeys need HTTPS in the browser)");
      this.material = null;
      return;
    }

    String certificateName = name(configFile, VariableSetting.TLS_CERTIFICATE);
    String keyName = name(configFile, VariableSetting.TLS_KEY);

    try {
      this.material =
          TlsMaterial.load(certificateName, ui.tls().certificate(), keyName, ui.tls().key());
    } catch (TlsException e) {
      throw new ConfigFileException("The TLS certificate cannot be served: " + e.getMessage(), e);
    }

    warn(material, clock.instant());
  }

  /**
   * Gives a connector TLS.
   *
   * @param connector the connector, not started
   * @param material the certificate and key
   */
  public static void applyTls(Connector connector, TlsMaterial material) {
    new SslConnectorCustomizer(LogFactory.getLog(TlsImpl.class), connector, Ssl.ClientAuth.NONE)
        .customize(material.bundle(), Map.of());
  }

  @Override
  public void onApplicationEvent(WebServerInitializedEvent event) {
    if (event.getApplicationContext().getServerNamespace() == null) {
      port = event.getWebServer().getPort();
    }
  }

  @Override
  public boolean https() {
    return material != null;
  }

  @Override
  public Optional<TlsMaterial> material() {
    return Optional.ofNullable(material);
  }

  @Override
  public int port() {
    return port;
  }

  private static void warn(TlsMaterial material, Instant now) {
    TlsCertificate c = material.describe(now);
    LOG.info("HTTPS with {}", c);

    try {
      material.checkDates(now);
    } catch (TlsException e) {
      LOG.warn("Serving HTTPS anyway, but {}: browsers will refuse it. Renew it.", e.getMessage());
    }

    if (c.warnings().contains(TlsWarning.SELF_SIGNED)) {
      LOG.warn(
          "The TLS certificate is self-signed: browsers warn, and passkeys work only on devices"
              + " that trust it");
    } else if (c.warnings().contains(TlsWarning.PRIVATE_ISSUER)) {
      LOG.warn(
          "The TLS certificate's issuer is not a public CA: passkeys work only on devices that"
              + " trust it");
    }
  }

  private static String name(ConfigFile configFile, VariableSetting setting) {
    return configFile.variable(setting).orElse(setting.property());
  }
}
