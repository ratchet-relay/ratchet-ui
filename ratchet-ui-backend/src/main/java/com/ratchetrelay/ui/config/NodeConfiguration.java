package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.repository.ClusterRepository;
import com.ratchetrelay.ui.repository.NodeRepository;
import com.ratchetrelay.ui.repository.impl.NodeRepositoryImpl;
import com.ratchetrelay.ui.service.ClusterNodeService;
import com.ratchetrelay.ui.service.impl.ClusterNodeServiceImpl;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Nodes, health, data groups and cluster settings. */
@Configuration(proxyBeanMethods = false)
public class NodeConfiguration {

    /** Reads through the SDK (tests put a fake in its place). */
    @Bean
    NodeRepository nodeGateway() {
        return new NodeRepositoryImpl();
    }

    /**
     * The nodes, groups and settings.
     *
     * @param wait how long a membership, leader or settings change waits for the cluster before
     *     answering 202 (property {@code ratchet.ui.cluster.change-wait}, 30 seconds)
     */
    @Bean
    ClusterNodeService clusterNodes(
            ClusterCalls calls,
            ClusterWrites writes,
            NodeRepository gateway,
            ClusterRepository clusters,
            @Value("${ratchet.ui.cluster.change-wait:30s}") Duration wait) {
        return new ClusterNodeServiceImpl(calls, writes, gateway, clusters, wait);
    }
}
