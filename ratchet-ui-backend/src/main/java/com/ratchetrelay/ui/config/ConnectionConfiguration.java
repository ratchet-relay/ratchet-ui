package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.config.impl.ClientFactoryImpl;
import com.ratchetrelay.ui.config.impl.ClientPoolImpl;
import com.ratchetrelay.ui.config.impl.ClusterConnectionsImpl;
import com.ratchetrelay.ui.job.ClientPoolSweepJob;
import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.ClientKeyService;
import com.ratchetrelay.ui.service.impl.AccessSettingServiceImpl;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** The clients of signed-in sessions. */
@Configuration(proxyBeanMethods = false)
public class ConnectionConfiguration {

    @Bean
    ClientFactory clientFactory() {
        return new ClientFactoryImpl();
    }

    /** Every client closes at shutdown. */
    @Bean(destroyMethod = "closeAll")
    ClientPool clientPool(Clock clock) {
        return new ClientPoolImpl(clock);
    }

    /** Registered with the servlet container by Spring Boot (an HTTP session listener). */
    @Bean
    ClientPoolListener clientPoolListener(ClientPool pool) {
        return new ClientPoolListener(pool);
    }

    @Bean
    AccessSettingService accessSettings(
            Environment environment,
            Database database,
            SettingRepository settings,
            AuditService audit) {
        return new AccessSettingServiceImpl(environment, database, settings, audit);
    }

    @Bean
    ClientPoolSweepJob clientPoolSweeper(ClientPool pool, AccessSettingService settings) {
        return new ClientPoolSweepJob(pool, settings);
    }

    @Bean
    ClusterConnections clusterConnections(
            ClusterRepository clusters,
            ClientKeyService keys,
            ClientFactory factory,
            ClientPool pool) {
        return new ClusterConnectionsImpl(clusters, keys, factory, pool);
    }
}
