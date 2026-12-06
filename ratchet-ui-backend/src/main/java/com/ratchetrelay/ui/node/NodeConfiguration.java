package com.ratchetrelay.ui.node;

import com.ratchetrelay.ui.rights.ClusterCalls;
import com.ratchetrelay.ui.rights.ClusterWrites;
import com.ratchetrelay.ui.store.ClusterRepository;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Nodes, health, data groups and cluster settings. */
@Configuration(proxyBeanMethods = false)
public class NodeConfiguration {

    /** Reads through the SDK (tests put a fake in its place). */
    @Bean
    NodeGateway nodeGateway() {
        return new SdkNodeGateway();
    }

    /**
     * The nodes, groups and settings.
     *
     * @param wait how long a membership, leader or settings change waits for the cluster before
     *     answering 202 (property {@code ratchet.ui.cluster.change-wait}, 30 seconds)
     */
    @Bean
    ClusterNodes clusterNodes(
            ClusterCalls calls,
            ClusterWrites writes,
            NodeGateway gateway,
            ClusterRepository clusters,
            @Value("${ratchet.ui.cluster.change-wait:30s}") Duration wait) {
        return new DefaultClusterNodes(calls, writes, gateway, clusters, wait);
    }
}
