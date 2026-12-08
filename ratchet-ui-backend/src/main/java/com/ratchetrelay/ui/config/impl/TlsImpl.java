package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.ui.config.ConfigFile;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.config.Tls;
import com.ratchetrelay.ui.exception.TlsException;
import com.ratchetrelay.ui.model.setup.Blocked;
import com.ratchetrelay.ui.model.setup.TlsChoice;
import com.ratchetrelay.ui.model.setup.TlsSwitch;
import com.ratchetrelay.ui.model.setup.VariableSetting;
import com.ratchetrelay.ui.support.TlsMaterial;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.catalina.Container;
import org.apache.catalina.Context;
import org.apache.catalina.LifecycleException;
import org.apache.catalina.Session;
import org.apache.catalina.connector.Connector;
import org.apache.commons.logging.LogFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.tomcat.SslConnectorCustomizer;
import org.springframework.boot.tomcat.TomcatWebServer;
import org.springframework.boot.web.server.Ssl;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;

/**
 * The {@link Tls}. At start, {@link #atStart()} decides (before Tomcat starts) whether the
 * connector gets TLS; the switch later reuses the same connector: it binds at start rather than at
 * init ({@code bindOnInit} false), so stopping it frees its port and starting it again binds the
 * port with TLS, every Spring setting of the connector kept.
 */
public final class TlsImpl implements Tls, ApplicationListener<WebServerInitializedEvent> {

  private static final Logger LOG = LoggerFactory.getLogger(TlsImpl.class);

  /** How long the switch waits: the request that asked for it is answered first. */
  private static final Duration SWITCH_DELAY = Duration.ofSeconds(1);

  private final RatchetUiConfiguration ui;
  private final ConfigFile configFile;
  private final Clock clock;
  private final Object lock = new Object();

  private volatile TlsMaterial material;
  private volatile boolean serving;
  private volatile boolean httpChosen;
  private volatile Blocked blocked;
  private volatile TlsSwitch switchState = TlsSwitch.NONE;
  private volatile TomcatWebServer webServer;
  private volatile int managementPort = -1;

  /**
   * @param ui the properties ({@code ratchet.ui.tls.*})
   * @param configFile the config file (whether it names the variables)
   * @param clock the clock
   */
  public TlsImpl(RatchetUiConfiguration ui, ConfigFile configFile, Clock clock) {
    this.ui = ui;
    this.configFile = configFile;
    this.clock = clock;
  }

  /**
   * At start, before Tomcat starts: the certificate to serve, when TLS is in force and usable. Off
   * ({@code ratchet.ui.tls.enabled} false): none. Named (the config file names a variable) or given
   * but a variable holds nothing: blocked {@link Blocked#TLS_NOT_SET}; not usable: {@link
   * Blocked#TLS_INVALID}. An expired certificate is served, with a warning in the log.
   *
   * @return what to serve, empty for plain HTTP
   */
  public Optional<TlsMaterial> atStart() {
    RatchetUiConfiguration.Tls tls = ui.tls();

    if (Boolean.FALSE.equals(tls.enabled())) {
      LOG.info("TLS is off (ratchet.ui.tls.enabled false): plain HTTP; HTTPS ends before this app");
      return Optional.empty();
    }

    String certificateName = name(VariableSetting.TLS_CERTIFICATE);
    String keyName = name(VariableSetting.TLS_KEY);
    boolean named =
        configFile.variable(VariableSetting.TLS_CERTIFICATE).isPresent()
            || configFile.variable(VariableSetting.TLS_KEY).isPresent();
    List<String> missing = new ArrayList<>();

    if (!isGiven(tls.certificate())) {
      missing.add(certificateName);
    }

    if (!isGiven(tls.key())) {
      missing.add(keyName);
    }

    if (missing.size() == 2 && !named) {
      LOG.info("No TLS certificate is set yet: plain HTTP until the setup wizard's TLS step");
      return Optional.empty();
    }

    if (!missing.isEmpty()) {
      blocked = Blocked.TLS_NOT_SET;
      LOG.error(
          "TLS is not fully set: {} hold nothing. Set them and restart.",
          String.join(", ", missing));
      return Optional.empty();
    }

    try {
      TlsMaterial loaded = TlsMaterial.load(certificateName, tls.certificate(), keyName, tls.key());
      warnOnDates(loaded);
      material = loaded;
      serving = true;
      LOG.info("HTTPS with {}", loaded.describe(clock.instant()));
      return Optional.of(loaded);
    } catch (TlsException e) {
      blocked = Blocked.TLS_INVALID;
      LOG.error(
          "The TLS certificate in force cannot be used: {}. Fix it and restart.", e.getMessage());
      return Optional.empty();
    }
  }

  /**
   * Gives a connector TLS from a certificate.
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
    String namespace = event.getApplicationContext().getServerNamespace();

    if ("management".equals(namespace)) {
      managementPort = event.getWebServer().getPort();
    } else if (namespace == null && event.getWebServer() instanceof TomcatWebServer tomcat) {
      webServer = tomcat;
    }
  }

  @Override
  public Optional<TlsChoice> choice() {
    if (serving) {
      return Optional.of(TlsChoice.HTTPS);
    }

    if (httpChosen || Boolean.FALSE.equals(ui.tls().enabled())) {
      return Optional.of(TlsChoice.HTTP);
    }

    return Optional.empty();
  }

  @Override
  public boolean serving() {
    return serving;
  }

  @Override
  public Optional<TlsMaterial> material() {
    return Optional.ofNullable(material);
  }

  @Override
  public Optional<Blocked> blocked() {
    return Optional.ofNullable(blocked);
  }

  @Override
  public TlsSwitch switchState() {
    return switchState;
  }

  @Override
  public int port() {
    TomcatWebServer server = webServer;
    return server == null ? -1 : server.getPort();
  }

  @Override
  public int managementPort() {
    return managementPort;
  }

  @Override
  public void chooseHttp() {
    httpChosen = true;
  }

  @Override
  public void switchToHttps(TlsMaterial next, int port, Runnable beforeStart) {
    synchronized (lock) {
      if (serving || switchState == TlsSwitch.SWITCHING) {
        throw new IllegalStateException("already on HTTPS, or switching");
      }

      material = next;
      switchState = TlsSwitch.SWITCHING;
    }

    Thread.ofVirtual().name("tls-switch").start(() -> runSwitch(next, port, beforeStart));
  }

  private void runSwitch(TlsMaterial next, int port, Runnable beforeStart) {
    Connector connector = null;
    int before = -1;

    try {
      Thread.sleep(SWITCH_DELAY);
      TomcatWebServer server = webServer;

      if (server == null) {
        throw new IllegalStateException("the web server is not known");
      }

      connector = server.getTomcat().getConnector();
      before = connector.getLocalPort();
      connector.stop();
      endSessions(server);
      beforeStart.run();
      applyTls(connector, next);
      connector.setPort(port);
      connector.start();
      serving = true;
      httpChosen = false;
      switchState = TlsSwitch.NONE;
      LOG.info("Switched to HTTPS on port {} with {}", port, next.describe(clock.instant()));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      switchState = TlsSwitch.FAILED;
    } catch (LifecycleException | RuntimeException e) {
      LOG.error(
          "Could not switch to HTTPS on port {}: {}. Restart the app: it serves HTTPS from the"
              + " config file.",
          port,
          e.getMessage());
      switchState = TlsSwitch.FAILED;
      material = null;
      restoreHttp(connector, before);
    }
  }

  /** After a failed switch: plain HTTP again on the port it had. */
  private static void restoreHttp(Connector connector, int port) {
    if (connector == null || port < 0) {
      return;
    }

    try {
      connector.stop();
      connector.setProperty("SSLEnabled", "false");
      connector.setScheme("http");
      connector.setSecure(false);
      connector.setPort(port);
      connector.start();
      LOG.info("Back on plain HTTP on port {}", port);
    } catch (LifecycleException | RuntimeException e) {
      LOG.error("Plain HTTP could not start again on port {}: {}", port, e.getMessage());
    }
  }

  /** Every session ends: its cookie and the first token crossed plain HTTP. */
  private static void endSessions(TomcatWebServer server) {
    for (Container host : server.getTomcat().getEngine().findChildren()) {
      for (Container child : host.findChildren()) {
        if (child instanceof Context context && context.getManager() != null) {
          for (Session session : context.getManager().findSessions()) {
            session.expire();
          }
        }
      }
    }
  }

  private void warnOnDates(TlsMaterial loaded) {
    try {
      loaded.checkDates(clock.instant());
    } catch (TlsException e) {
      LOG.warn("Serving HTTPS anyway, but {}: browsers will refuse it. Renew it.", e.getMessage());
    }
  }

  private String name(VariableSetting setting) {
    return configFile.variable(setting).orElse(setting.defaultVariable());
  }

  private static boolean isGiven(String value) {
    return value != null && !value.isBlank();
  }
}
