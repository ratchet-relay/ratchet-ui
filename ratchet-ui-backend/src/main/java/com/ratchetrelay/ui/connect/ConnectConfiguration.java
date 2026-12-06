package com.ratchetrelay.ui.connect;

import com.ratchetrelay.ui.store.ClusterRepository;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The clients of signed-in sessions. */
@Configuration(proxyBeanMethods = false)
public class ConnectConfiguration {

    @Bean
    ClientFactory clientFactory() {
        return new SdkClientFactory();
    }

    /** Every client closes at shutdown. */
    @Bean(destroyMethod = "closeAll")
    ClientPool clientPool(Clock clock) {
        return new MemoryClientPool(clock);
    }

    /** Registered with the servlet container by Spring Boot (an HTTP session listener). */
    @Bean
    ClientPoolListener clientPoolListener(ClientPool pool) {
        return new ClientPoolListener(pool);
    }

    @Bean
    ClientPoolSweeper clientPoolSweeper(ClientPool pool,
                                        @Value("${ratchet.ui.cluster.idle-close-seconds:300}") long idleSeconds) {
        return new ClientPoolSweeper(pool, Duration.ofSeconds(idleSeconds));
    }

    @Bean
    ClusterConnections clusterConnections(ClusterRepository clusters, ClientKeys keys, ClientFactory factory,
                                          ClientPool pool) {
        return new DefaultClusterConnections(clusters, keys, factory, pool);
    }
}
