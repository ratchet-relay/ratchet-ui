package com.ratchetrelay.ui.connect;

import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.store.ClusterRepository;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.SettingRepository;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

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
    AccessSettings accessSettings(
            Environment environment,
            Database database,
            SettingRepository settings,
            AuditLog audit) {
        return new StoredAccessSettings(environment, database, settings, audit);
    }

    @Bean
    ClientPoolSweeper clientPoolSweeper(ClientPool pool, AccessSettings settings) {
        return new ClientPoolSweeper(pool, settings);
    }

    @Bean
    ClusterConnections clusterConnections(
            ClusterRepository clusters, ClientKeys keys, ClientFactory factory, ClientPool pool) {
        return new DefaultClusterConnections(clusters, keys, factory, pool);
    }
}
