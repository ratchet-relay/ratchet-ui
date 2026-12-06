package com.ratchetrelay.ui.rights;

import com.ratchetrelay.ui.cert.UserCertificates;
import com.ratchetrelay.ui.connect.ClusterConnections;
import com.ratchetrelay.ui.store.ClusterRepository;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Users' rights on clusters. */
@Configuration(proxyBeanMethods = false)
public class RightsConfiguration {

    /** Also a session listener (Spring Boot registers it with the servlet container). */
    @Bean
    DefaultRightsService rightsService(ClusterRepository clusters, UserCertificates certificates,
                                       ClusterConnections connections, Clock clock,
                                       @Value("${ratchet.ui.rights.cache-seconds:60}") long cacheSeconds) {
        return new DefaultRightsService(clusters, certificates, connections, clock, Duration.ofSeconds(cacheSeconds));
    }
}
