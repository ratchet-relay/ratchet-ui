package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.config.impl.TlsImpl;
import com.ratchetrelay.ui.support.TlsMaterial;
import java.time.Clock;
import java.util.Optional;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * TLS on the app's port: HTTPS from the certificate in force at start, else plain HTTP until the
 * wizard's TLS step switches the running app ({@link Tls}).
 */
@Configuration(proxyBeanMethods = false)
public class TlsConfiguration {

  @Bean
  TlsImpl tls(RatchetUiConfiguration ui, ConfigFile configFile, Clock clock) {
    return new TlsImpl(ui, configFile, clock);
  }

  /**
   * The app's connector: bound when started, not when made, so the TLS switch can free its port and
   * bind it again; with TLS from the start when the certificate in force can be served.
   */
  @Bean
  WebServerFactoryCustomizer<TomcatServletWebServerFactory> tlsConnector(TlsImpl tls) {
    return factory -> {
      Optional<TlsMaterial> material = tls.atStart();
      factory.addConnectorCustomizers(connector -> {
        connector.setProperty("bindOnInit", "false");
        material.ifPresent(m -> TlsImpl.applyTls(connector, m));
      });
    };
  }
}
