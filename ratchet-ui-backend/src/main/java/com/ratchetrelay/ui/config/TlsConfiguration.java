package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.config.impl.TlsImpl;
import java.time.Clock;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** HTTPS on the app's port from the certificate and key the config file names ({@link Tls}). */
@Configuration(proxyBeanMethods = false)
public class TlsConfiguration {

  @Bean
  TlsImpl tls(RatchetUiConfiguration ui, ConfigFile configFile, Clock clock) {
    return new TlsImpl(ui, configFile, clock);
  }

  /** The app's connector with TLS (the management server's is not customized: plain HTTP). */
  @Bean
  WebServerFactoryCustomizer<TomcatServletWebServerFactory> tlsConnector(TlsImpl tls) {
    return factory ->
        tls.material().ifPresent(m -> factory.addConnectorCustomizers(c -> TlsImpl.applyTls(c, m)));
  }
}
